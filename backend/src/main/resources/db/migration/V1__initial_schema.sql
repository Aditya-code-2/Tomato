-- =====================================================================
-- Tomato Live - V1 Initial Normalized Schema (MySQL 8 / InnoDB)
-- Design goals:
--   - UUIDv7 CHAR(36) primary keys (time-ordered, API-contract friendly)
--   - VARCHAR + CHECK instead of ENUM for safe online schema evolution
--   - Stored generated columns + UNIQUE keys preventing double-assignment
--     and duplicate pending offers at the database engine layer
--   - CHECK constraints protecting rider capacity invariants
--   - Zero high-frequency 5s GPS ping tables in MySQL (stored in Redis GEO)
-- =====================================================================

CREATE TABLE users (
    id            CHAR(36)     NOT NULL,
    email         VARCHAR(160) NOT NULL,
    phone         VARCHAR(24)  NULL,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(24)  NOT NULL,
    status        VARCHAR(24)  NOT NULL DEFAULT 'ACTIVE',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT uk_users_phone UNIQUE (phone),
    CONSTRAINT chk_users_role CHECK (role IN ('CUSTOMER', 'RESTAURANT', 'RIDER', 'ADMIN')),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE refresh_tokens (
    id          CHAR(36)    NOT NULL,
    user_id     CHAR(36)    NOT NULL,
    token_hash  CHAR(64)    NOT NULL,
    family_id   CHAR(36)    NOT NULL,
    expires_at  DATETIME(3) NOT NULL,
    revoked_at  DATETIME(3) NULL,
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_refresh_tokens PRIMARY KEY (id),
    CONSTRAINT uk_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_refresh_tokens_user (user_id, revoked_at),
    INDEX idx_refresh_tokens_family (family_id),
    INDEX idx_refresh_tokens_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE customers (
    id              CHAR(36)     NOT NULL,
    user_id         CHAR(36)     NOT NULL,
    full_name       VARCHAR(120) NOT NULL,
    default_address VARCHAR(255) NULL,
    default_lat     DECIMAL(9,6) NULL,
    default_lng     DECIMAL(9,6) NULL,
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_customers PRIMARY KEY (id),
    CONSTRAINT uk_customers_user UNIQUE (user_id),
    CONSTRAINT fk_customers_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE restaurants (
    id               CHAR(36)     NOT NULL,
    user_id          CHAR(36)     NOT NULL,
    name             VARCHAR(160) NOT NULL,
    lat              DECIMAL(9,6) NOT NULL,
    lng              DECIMAL(9,6) NOT NULL,
    avg_prep_minutes INT          NOT NULL DEFAULT 15,
    is_open          BOOLEAN      NOT NULL DEFAULT TRUE,
    address          VARCHAR(255) NULL,
    created_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_restaurants PRIMARY KEY (id),
    CONSTRAINT fk_restaurants_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_restaurants_lat CHECK (lat BETWEEN -90 AND 90),
    CONSTRAINT chk_restaurants_lng CHECK (lng BETWEEN -180 AND 180),
    CONSTRAINT chk_restaurants_prep CHECK (avg_prep_minutes >= 0),
    INDEX idx_restaurants_user (user_id),
    INDEX idx_restaurants_open (is_open)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE restaurant_menu_items (
    id            CHAR(36)      NOT NULL,
    restaurant_id CHAR(36)      NOT NULL,
    name          VARCHAR(160)  NOT NULL,
    description   TEXT          NULL,
    price         DECIMAL(10,2) NOT NULL,
    is_available  BOOLEAN       NOT NULL DEFAULT TRUE,
    category      VARCHAR(64)   NULL,
    image_url     VARCHAR(512)  NULL,
    created_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_menu_items PRIMARY KEY (id),
    CONSTRAINT fk_menu_items_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id) ON DELETE CASCADE,
    CONSTRAINT chk_menu_items_price CHECK (price >= 0),
    INDEX idx_menu_items_restaurant_avail (restaurant_id, is_available)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE riders (
    id                CHAR(36)     NOT NULL,
    user_id           CHAR(36)     NOT NULL,
    full_name         VARCHAR(120) NOT NULL,
    capacity          INT          NOT NULL DEFAULT 2,
    active_deliveries INT          NOT NULL DEFAULT 0,
    reserved_offers   INT          NOT NULL DEFAULT 0,
    availability      VARCHAR(24)  NOT NULL DEFAULT 'OFFLINE',
    last_known_lat    DECIMAL(9,6) NULL,
    last_known_lng    DECIMAL(9,6) NULL,
    last_seen_at      DATETIME(3)  NULL,
    version           INT          NOT NULL DEFAULT 0,
    created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_riders PRIMARY KEY (id),
    CONSTRAINT uk_riders_user UNIQUE (user_id),
    CONSTRAINT fk_riders_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_riders_availability CHECK (availability IN ('OFFLINE', 'ONLINE', 'SUSPENDED')),
    CONSTRAINT chk_riders_capacity_pos CHECK (capacity > 0),
    CONSTRAINT chk_riders_active_nn CHECK (active_deliveries >= 0),
    CONSTRAINT chk_riders_reserved_nn CHECK (reserved_offers >= 0),
    CONSTRAINT chk_riders_load_limit CHECK ((active_deliveries + reserved_offers) <= capacity),
    INDEX idx_riders_availability_seen (availability, last_seen_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE orders (
    id                CHAR(36)      NOT NULL,
    customer_id       CHAR(36)      NOT NULL,
    restaurant_id     CHAR(36)      NOT NULL,
    assigned_rider_id CHAR(36)      NULL,
    status            VARCHAR(24)   NOT NULL DEFAULT 'PLACED',
    payment_status    VARCHAR(24)   NOT NULL DEFAULT 'PENDING',
    total_amount      DECIMAL(10,2) NOT NULL,
    currency          CHAR(3)       NOT NULL DEFAULT 'INR',
    delivery_lat      DECIMAL(9,6)  NOT NULL,
    delivery_lng      DECIMAL(9,6)  NOT NULL,
    delivery_address  VARCHAR(255)  NULL,
    idempotency_key   VARCHAR(64)   NULL,
    dispatch_attempts INT           NOT NULL DEFAULT 0,
    current_radius_m  INT           NOT NULL DEFAULT 2000,
    version           INT           NOT NULL DEFAULT 0,
    accepted_at       DATETIME(3)   NULL,
    ready_at          DATETIME(3)   NULL,
    picked_up_at      DATETIME(3)   NULL,
    delivered_at      DATETIME(3)   NULL,
    cancelled_at      DATETIME(3)   NULL,
    cancel_reason     VARCHAR(255)  NULL,
    created_at        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_orders PRIMARY KEY (id),
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_orders_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT fk_orders_rider FOREIGN KEY (assigned_rider_id) REFERENCES riders (id),
    CONSTRAINT uk_orders_customer_idem UNIQUE (customer_id, idempotency_key),
    CONSTRAINT chk_orders_status CHECK (status IN ('PLACED', 'ACCEPTED', 'READY', 'PICKED_UP', 'DELIVERED', 'CANCELLED')),
    CONSTRAINT chk_orders_payment_status CHECK (payment_status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'REFUNDED')),
    CONSTRAINT chk_orders_total CHECK (total_amount >= 0),
    INDEX idx_orders_customer_created (customer_id, created_at DESC),
    INDEX idx_orders_restaurant_status (restaurant_id, status, created_at DESC),
    INDEX idx_orders_rider_status (assigned_rider_id, status),
    INDEX idx_orders_status_ready (status, ready_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE order_items (
    id                  CHAR(36)      NOT NULL,
    order_id            CHAR(36)      NOT NULL,
    menu_item_id        CHAR(36)      NOT NULL,
    item_name_snapshot  VARCHAR(160)  NOT NULL,
    unit_price_snapshot DECIMAL(10,2) NOT NULL,
    quantity            INT           NOT NULL,
    line_total          DECIMAL(10,2) NOT NULL,
    CONSTRAINT pk_order_items PRIMARY KEY (id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_order_items_menu FOREIGN KEY (menu_item_id) REFERENCES restaurant_menu_items (id),
    CONSTRAINT chk_order_items_qty CHECK (quantity > 0),
    CONSTRAINT chk_order_items_price CHECK (unit_price_snapshot >= 0 AND line_total >= 0),
    INDEX idx_order_items_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payments (
    id                  CHAR(36)      NOT NULL,
    order_id            CHAR(36)      NOT NULL,
    provider_payment_id VARCHAR(128)  NULL,
    amount              DECIMAL(10,2) NOT NULL,
    currency            CHAR(3)       NOT NULL DEFAULT 'INR',
    status              VARCHAR(24)   NOT NULL DEFAULT 'INITIATED',
    paid_at             DATETIME(3)   NULL,
    created_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_payments PRIMARY KEY (id),
    CONSTRAINT uk_payments_provider_id UNIQUE (provider_payment_id),
    CONSTRAINT fk_payments_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT chk_payments_status CHECK (status IN ('INITIATED', 'SUCCEEDED', 'FAILED', 'REFUNDED')),
    CONSTRAINT chk_payments_amount CHECK (amount >= 0),
    INDEX idx_payments_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE rider_offers (
    id                  CHAR(36)     NOT NULL,
    order_id            CHAR(36)     NOT NULL,
    rider_id            CHAR(36)     NOT NULL,
    status              VARCHAR(24)  NOT NULL DEFAULT 'PENDING',
    distance_km         DECIMAL(8,2) NULL,
    rank_score          DECIMAL(8,3) NULL,
    attempt_number      INT          NOT NULL DEFAULT 1,
    -- Enforces at most ONE PENDING offer per order across all workers/instances
    pending_order_guard CHAR(36) GENERATED ALWAYS AS (CASE WHEN status = 'PENDING' THEN order_id ELSE NULL END) STORED,
    expires_at          DATETIME(3)  NOT NULL,
    responded_at        DATETIME(3)  NULL,
    created_at          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_rider_offers PRIMARY KEY (id),
    CONSTRAINT uk_pending_order_offer UNIQUE (pending_order_guard),
    CONSTRAINT fk_rider_offers_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_rider_offers_rider FOREIGN KEY (rider_id) REFERENCES riders (id),
    CONSTRAINT chk_rider_offers_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'EXPIRED', 'CANCELLED')),
    INDEX idx_rider_offers_rider_status_exp (rider_id, status, expires_at),
    INDEX idx_rider_offers_status_exp (status, expires_at),
    INDEX idx_rider_offers_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE rider_assignments (
    id                 CHAR(36)    NOT NULL,
    order_id           CHAR(36)    NOT NULL,
    rider_id           CHAR(36)    NOT NULL,
    offer_id           CHAR(36)    NOT NULL,
    status             VARCHAR(24) NOT NULL DEFAULT 'ASSIGNED',
    -- Enforces at most ONE active assignment per order across all instances
    active_order_guard CHAR(36) GENERATED ALWAYS AS (CASE WHEN status IN ('ASSIGNED', 'PICKED_UP') THEN order_id ELSE NULL END) STORED,
    assigned_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at       DATETIME(3) NULL,
    released_at        DATETIME(3) NULL,
    CONSTRAINT pk_rider_assignments PRIMARY KEY (id),
    CONSTRAINT uk_rider_assignments_offer UNIQUE (offer_id),
    CONSTRAINT uk_active_order_assignment UNIQUE (active_order_guard),
    CONSTRAINT fk_rider_assignments_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_rider_assignments_rider FOREIGN KEY (rider_id) REFERENCES riders (id),
    CONSTRAINT fk_rider_assignments_offer FOREIGN KEY (offer_id) REFERENCES rider_offers (id),
    CONSTRAINT chk_rider_assignments_status CHECK (status IN ('ASSIGNED', 'PICKED_UP', 'COMPLETED', 'RELEASED')),
    INDEX idx_rider_assignments_rider_status (rider_id, status),
    INDEX idx_rider_assignments_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE idempotency_keys (
    id              CHAR(36)     NOT NULL,
    actor_id        CHAR(36)     NOT NULL,
    idem_key        VARCHAR(64)  NOT NULL,
    endpoint        VARCHAR(64)  NOT NULL,
    request_hash    VARCHAR(128) NOT NULL,
    response_status INT          NOT NULL,
    response_body   JSON         NULL,
    expires_at      DATETIME(3)  NOT NULL,
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_idempotency_keys PRIMARY KEY (id),
    CONSTRAINT uk_idempotency_actor_endpoint_key UNIQUE (actor_id, endpoint, idem_key),
    INDEX idx_idempotency_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE webhook_events (
    id                CHAR(36)     NOT NULL,
    provider_event_id VARCHAR(128) NOT NULL,
    event_type        VARCHAR(64)  NOT NULL,
    signature_header  VARCHAR(255) NULL,
    signature_valid   BOOLEAN      NOT NULL DEFAULT FALSE,
    payload           JSON         NOT NULL,
    process_status    VARCHAR(24)  NOT NULL DEFAULT 'RECEIVED',
    error_message     VARCHAR(255) NULL,
    received_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    processed_at      DATETIME(3)  NULL,
    CONSTRAINT pk_webhook_events PRIMARY KEY (id),
    CONSTRAINT uk_webhook_events_provider_id UNIQUE (provider_event_id),
    CONSTRAINT chk_webhook_process_status CHECK (process_status IN ('RECEIVED', 'PROCESSED', 'IGNORED', 'FAILED')),
    INDEX idx_webhook_events_received (received_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE delivery_tracking_events (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_id    CHAR(36)        NOT NULL,
    rider_id    CHAR(36)        NULL,
    event_type  VARCHAR(48)     NOT NULL,
    from_status VARCHAR(32)     NULL,
    to_status   VARCHAR(32)     NULL,
    lat         DECIMAL(9,6)    NULL,
    lng         DECIMAL(9,6)    NULL,
    eta_seconds INT             NULL,
    metadata    JSON            NULL,
    created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_delivery_tracking_events PRIMARY KEY (id),
    CONSTRAINT fk_tracking_events_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    INDEX idx_tracking_events_order_created (order_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE support_conversations (
    id             CHAR(36)    NOT NULL,
    customer_id    CHAR(36)    NOT NULL,
    order_id       CHAR(36)    NULL,
    delay_category VARCHAR(32) NOT NULL DEFAULT 'NONE',
    status         VARCHAR(24) NOT NULL DEFAULT 'OPEN',
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_support_conversations PRIMARY KEY (id),
    CONSTRAINT fk_support_conv_customer FOREIGN KEY (customer_id) REFERENCES customers (id) ON DELETE CASCADE,
    CONSTRAINT fk_support_conv_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE SET NULL,
    CONSTRAINT chk_support_delay_cat CHECK (delay_category IN ('NONE', 'RESTAURANT', 'RIDER_UNAVAILABLE', 'TRAFFIC', 'PAYMENT', 'TECHNICAL')),
    CONSTRAINT chk_support_status CHECK (status IN ('OPEN', 'RESOLVED')),
    INDEX idx_support_conv_customer (customer_id, created_at DESC),
    INDEX idx_support_conv_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE support_messages (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    conversation_id CHAR(36)        NOT NULL,
    role            VARCHAR(16)     NOT NULL,
    content         TEXT            NULL,
    tool_calls      JSON            NULL,
    created_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_support_messages PRIMARY KEY (id),
    CONSTRAINT fk_support_messages_conv FOREIGN KEY (conversation_id) REFERENCES support_conversations (id) ON DELETE CASCADE,
    CONSTRAINT chk_support_msg_role CHECK (role IN ('USER', 'ASSISTANT', 'TOOL')),
    INDEX idx_support_messages_conv (conversation_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE outbox_events (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    aggregate_type VARCHAR(64)     NOT NULL,
    aggregate_id   CHAR(36)        NOT NULL,
    event_type     VARCHAR(64)     NOT NULL,
    event_key      VARCHAR(128)    NOT NULL,
    payload        JSON            NOT NULL,
    status         VARCHAR(24)     NOT NULL DEFAULT 'PENDING',
    retry_count    INT             NOT NULL DEFAULT 0,
    available_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    published_at   DATETIME(3)     NULL,
    CONSTRAINT pk_outbox_events PRIMARY KEY (id),
    CONSTRAINT uk_outbox_event_key UNIQUE (event_key),
    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
    INDEX idx_outbox_poll (status, available_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE audit_logs (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    actor_id    CHAR(36)        NULL,
    actor_role  VARCHAR(32)     NULL,
    action      VARCHAR(64)     NOT NULL,
    target_type VARCHAR(64)     NULL,
    target_id   CHAR(36)        NULL,
    metadata    JSON            NULL,
    ip_address  VARCHAR(45)     NULL,
    created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_audit_logs PRIMARY KEY (id),
    INDEX idx_audit_logs_actor (actor_id, created_at DESC),
    INDEX idx_audit_logs_target (target_type, target_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
