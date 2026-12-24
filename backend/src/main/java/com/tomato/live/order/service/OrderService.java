package com.tomato.live.order.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.OwnershipGuard;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.BadRequestException;
import com.tomato.live.common.exception.ConflictException;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.common.util.GeoUtils;
import com.tomato.live.common.util.IdGenerator;
import com.tomato.live.customer.entity.Customer;
import com.tomato.live.customer.repository.CustomerRepository;
import com.tomato.live.dispatch.service.OfferService;
import com.tomato.live.dispatch.service.OutboxWriter;
import com.tomato.live.order.dto.OrderDtos;
import com.tomato.live.order.entity.DeliveryTrackingEvent;
import com.tomato.live.order.entity.IdempotencyKey;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderItem;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.DeliveryTrackingEventRepository;
import com.tomato.live.order.repository.IdempotencyKeyRepository;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.payment.entity.Payment;
import com.tomato.live.payment.repository.PaymentRepository;
import com.tomato.live.restaurant.entity.Restaurant;
import com.tomato.live.restaurant.entity.RestaurantMenuItem;
import com.tomato.live.restaurant.repository.RestaurantMenuItemRepository;
import com.tomato.live.restaurant.repository.RestaurantRepository;
import com.tomato.live.tracking.dto.TrackingDtos;
import com.tomato.live.tracking.service.EtaService;
import com.tomato.live.tracking.service.TrackingEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final String CREATE_ORDER_ENDPOINT = "POST:/api/orders";
    private static final long IDEMPOTENCY_TTL_HOURS = 24L;
    private static final String DEFAULT_CURRENCY = "INR";

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final RestaurantRepository restaurantRepository;
    private final RestaurantMenuItemRepository menuItemRepository;
    private final PaymentRepository paymentRepository;
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final DeliveryTrackingEventRepository trackingEventRepository;
    private final OrderStateMachine stateMachine;
    private final OutboxWriter outboxWriter;
    private final OfferService offerService;
    private final OwnershipGuard ownershipGuard;
    private final TrackingEventPublisher trackingPublisher;
    private final EtaService etaService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public OrderService(OrderRepository orderRepository,
                        CustomerRepository customerRepository,
                        RestaurantRepository restaurantRepository,
                        RestaurantMenuItemRepository menuItemRepository,
                        PaymentRepository paymentRepository,
                        IdempotencyKeyRepository idempotencyKeyRepository,
                        DeliveryTrackingEventRepository trackingEventRepository,
                        OrderStateMachine stateMachine,
                        OutboxWriter outboxWriter,
                        OfferService offerService,
                        OwnershipGuard ownershipGuard,
                        TrackingEventPublisher trackingPublisher,
                        EtaService etaService,
                        ObjectMapper objectMapper,
                        Clock clock,
                        TransactionTemplate transactionTemplate) {
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
        this.paymentRepository = paymentRepository;
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.trackingEventRepository = trackingEventRepository;
        this.stateMachine = stateMachine;
        this.outboxWriter = outboxWriter;
        this.offerService = offerService;
        this.ownershipGuard = ownershipGuard;
        this.trackingPublisher = trackingPublisher;
        this.etaService = etaService;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
    }

    public OrderDtos.OrderResponse createOrder(UserPrincipal principal,
                                               OrderDtos.CreateOrderRequest request,
                                               String idempotencyKeyHeader) {
        if (principal.role() != Role.CUSTOMER) {
            throw new ForbiddenException("CUSTOMER_ONLY", "Only customers can place orders");
        }

        String idemKey = normalizeIdempotencyKey(idempotencyKeyHeader);
        String requestHash = hashCreateRequest(request);

        try {
            return transactionTemplate.execute(status ->
                    createOrderInTx(principal, request, idemKey, requestHash));
        } catch (DataIntegrityViolationException ex) {
            if (idemKey != null) {
                // Losing thread in a concurrent Idempotency-Key race: read winner's committed response.
                Optional<IdempotencyKey> winner = transactionTemplate.execute(status ->
                        idempotencyKeyRepository.findByActorIdAndEndpointAndIdemKey(
                                principal.actorId(), CREATE_ORDER_ENDPOINT, idemKey));
                if (winner != null && winner.isPresent()) {
                    IdempotencyKey key = winner.get();
                    if (!key.getRequestHash().equals(requestHash)) {
                        throw new ConflictException(
                                "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD",
                                "Idempotency-Key was already used with a different request payload"
                        );
                    }
                    log.info("Idempotent concurrent replay for customer {} key {}", principal.actorId(), idemKey);
                    return deserializeOrder(key.getResponseBody());
                }
                throw new ConflictException(
                        "IDEMPOTENCY_REQUEST_IN_PROGRESS",
                        "A request with this Idempotency-Key is currently being processed"
                );
            }
            throw ex;
        }
    }

    private OrderDtos.OrderResponse createOrderInTx(UserPrincipal principal,
                                                    OrderDtos.CreateOrderRequest request,
                                                    String idemKey,
                                                    String requestHash) {

        // Idempotency replay / conflict check before mutating state
        if (idemKey != null) {
            Optional<IdempotencyKey> existing = idempotencyKeyRepository
                    .findByActorIdAndEndpointAndIdemKey(principal.actorId(), CREATE_ORDER_ENDPOINT, idemKey);
            if (existing.isPresent()) {
                IdempotencyKey key = existing.get();
                if (!key.getRequestHash().equals(requestHash)) {
                    throw new ConflictException(
                            "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD",
                            "Idempotency-Key was already used with a different request payload"
                    );
                }
                log.info("Idempotent replay for customer {} key {}", principal.actorId(), idemKey);
                return deserializeOrder(key.getResponseBody());
            }
        }

        Customer customer = customerRepository.findById(principal.actorId())
                .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Customer profile not found"));
        Restaurant restaurant = restaurantRepository.findById(request.restaurantId())
                .orElseThrow(() -> new ResourceNotFoundException("RESTAURANT_NOT_FOUND", "Restaurant not found"));
        if (!restaurant.isOpen()) {
            throw new ConflictException("RESTAURANT_CLOSED", "Restaurant is currently closed");
        }

        BigDecimal deliveryLat = request.deliveryLat() != null ? request.deliveryLat() : customer.getDefaultLat();
        BigDecimal deliveryLng = request.deliveryLng() != null ? request.deliveryLng() : customer.getDefaultLng();
        if (deliveryLat == null || deliveryLng == null
                || !GeoUtils.isValidCoordinate(deliveryLat.doubleValue(), deliveryLng.doubleValue())) {
            throw new BadRequestException("DELIVERY_LOCATION_REQUIRED",
                    "Valid delivery_lat and delivery_lng coordinates are required");
        }
        String deliveryAddress = request.deliveryAddress() != null && !request.deliveryAddress().isBlank()
                ? request.deliveryAddress().trim()
                : customer.getDefaultAddress();

        // Consolidate duplicate menu item IDs and compute totals STRICTLY server-side
        Map<String, Integer> qtyByItemId = new LinkedHashMap<>();
        for (OrderDtos.OrderItemRequest itemReq : request.items()) {
            qtyByItemId.merge(itemReq.menuItemId(), itemReq.quantity(), Integer::sum);
        }

        List<RestaurantMenuItem> menuItems = menuItemRepository
                .findByRestaurantIdAndIdIn(restaurant.getId(), qtyByItemId.keySet());
        Map<String, RestaurantMenuItem> menuById = menuItems.stream()
                .collect(Collectors.toMap(RestaurantMenuItem::getId, m -> m));

        if (menuById.size() != qtyByItemId.size()) {
            throw new BadRequestException("INVALID_MENU_ITEM",
                    "One or more menu items do not exist for the selected restaurant");
        }

        BigDecimal totalAmount = BigDecimal.ZERO;
        Order order = new Order(
                IdGenerator.nextId(),
                customer,
                restaurant,
                BigDecimal.ZERO,
                DEFAULT_CURRENCY,
                deliveryLat.setScale(6, RoundingMode.HALF_UP),
                deliveryLng.setScale(6, RoundingMode.HALF_UP),
                deliveryAddress,
                idemKey
        );

        for (Map.Entry<String, Integer> entry : qtyByItemId.entrySet()) {
            RestaurantMenuItem menuItem = menuById.get(entry.getKey());
            if (!menuItem.isAvailable()) {
                throw new ConflictException("MENU_ITEM_UNAVAILABLE",
                        "Menu item is currently unavailable: " + menuItem.getName());
            }
            int qty = entry.getValue();
            BigDecimal unitPrice = menuItem.getPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(lineTotal);

            order.addItem(new OrderItem(
                    IdGenerator.nextId(),
                    menuItem,
                    menuItem.getName(),
                    unitPrice,
                    qty,
                    lineTotal
            ));
        }

        // Re-construct with authoritative total
        Order finalized = new Order(
                order.getId(),
                customer,
                restaurant,
                totalAmount.setScale(2, RoundingMode.HALF_UP),
                DEFAULT_CURRENCY,
                order.getDeliveryLat(),
                order.getDeliveryLng(),
                deliveryAddress,
                idemKey
        );
        for (OrderItem item : order.getItems()) {
            finalized.addItem(new OrderItem(
                    item.getId(),
                    item.getMenuItem(),
                    item.getItemNameSnapshot(),
                    item.getUnitPriceSnapshot(),
                    item.getQuantity(),
                    item.getLineTotal()
            ));
        }

        finalized = orderRepository.saveAndFlush(finalized);

        Payment payment = new Payment(IdGenerator.nextId(), finalized, finalized.getTotalAmount(), DEFAULT_CURRENCY);
        paymentRepository.save(payment);

        Instant now = clock.instant();
        trackingEventRepository.save(new DeliveryTrackingEvent(
                finalized,
                null,
                "ORDER_PLACED",
                null,
                OrderStatus.PLACED.name(),
                "{\"payment_status\":\"PENDING\"}",
                now
        ));

        OrderDtos.OrderResponse response = toOrderResponse(finalized);

        if (idemKey != null) {
            idempotencyKeyRepository.saveAndFlush(new IdempotencyKey(
                    IdGenerator.nextId(),
                    principal.actorId(),
                    idemKey,
                    CREATE_ORDER_ENDPOINT,
                    requestHash,
                    201,
                    serializeOrder(response),
                    now.plus(IDEMPOTENCY_TTL_HOURS, ChronoUnit.HOURS),
                    now
            ));
        }

        log.info("Order {} placed by customer {} at restaurant {} total={}",
                finalized.getId(), customer.getId(), restaurant.getId(), finalized.getTotalAmount());
        return response;
    }

    @Transactional
    public OrderDtos.OrderResponse updateStatus(UserPrincipal principal,
                                                String orderId,
                                                OrderDtos.UpdateOrderStatusRequest request) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));

        enforceActorOwnershipForOrderMutation(principal, order, request.status());
        stateMachine.validateTransition(order.getStatus(), request.status(), order.getPaymentStatus(), principal.role());

        Instant now = clock.instant();
        OrderStatus fromStatus = order.getStatus();
        OrderStatus toStatus = request.status();

        order.setStatus(toStatus);
        switch (toStatus) {
            case ACCEPTED -> order.setAcceptedAt(now);
            case READY -> order.setReadyAt(now);
            case PICKED_UP -> order.setPickedUpAt(now);
            case DELIVERED -> order.setDeliveredAt(now);
            case CANCELLED -> {
                order.setCancelledAt(now);
                order.setCancelReason(request.reason());
            }
            case PLACED -> {}
        }

        orderRepository.saveAndFlush(order);

        String riderId = order.getAssignedRider() != null ? order.getAssignedRider().getId() : null;
        if (toStatus == OrderStatus.PICKED_UP) {
            offerService.onOrderPickedUp(order.getId());
        } else if (toStatus == OrderStatus.DELIVERED) {
            offerService.onOrderDelivered(order.getId(), riderId, now);
        } else if (toStatus == OrderStatus.CANCELLED) {
            offerService.onOrderCancelled(order.getId(), riderId, now);
        }

        trackingEventRepository.save(new DeliveryTrackingEvent(
                order,
                riderId,
                "ORDER_STATUS_CHANGED",
                fromStatus.name(),
                toStatus.name(),
                buildStatusMetadata(principal, request.reason()),
                now
        ));

        // Critical invariant: READY writes ORDER_READY to transactional outbox and returns immediately.
        // Dispatch NEVER runs inside this HTTP request.
        if (toStatus == OrderStatus.READY) {
            outboxWriter.recordEvent(
                    "ORDER",
                    order.getId(),
                    "ORDER_READY",
                    "ORDER_READY:" + order.getId(),
                    Map.of(
                            "order_id", order.getId(),
                            "restaurant_id", order.getRestaurant().getId(),
                            "restaurant_lat", order.getRestaurant().getLat(),
                            "restaurant_lng", order.getRestaurant().getLng(),
                            "ready_at", now.toString()
                    )
            );
        } else if (toStatus == OrderStatus.CANCELLED) {
            outboxWriter.recordEvent(
                    "ORDER",
                    order.getId(),
                    "ORDER_CANCELLED",
                    "ORDER_CANCELLED:" + order.getId(),
                    Map.of(
                            "order_id", order.getId(),
                            "from_status", fromStatus.name(),
                            "reason", request.reason() != null ? request.reason() : "",
                            "cancelled_at", now.toString()
                    )
            );
        }

        log.info("Order {} transitioned {} -> {} by {} ({})",
                order.getId(), fromStatus, toStatus, principal.role(), principal.actorId());

        Order detailed = orderRepository.findByIdWithDetails(order.getId()).orElse(order);
        trackingPublisher.publish(new TrackingDtos.TrackingEvent(
                "status",
                detailed.getId(),
                detailed.getStatus().name(),
                detailed.getAssignedRider() != null ? detailed.getAssignedRider().getId() : null,
                detailed.getAssignedRider() != null ? detailed.getAssignedRider().getFullName() : null,
                null,
                null,
                etaService.progressPercent(detailed.getStatus(), detailed.getAssignedRider() != null),
                now
        ));
        return toOrderResponse(detailed);
    }

    /**
     * Internal system transition used by verified payment webhooks (Phase 7).
     * Assumes the caller already holds the order row lock inside an active transaction.
     */
    @Transactional
    public void markPaymentSucceededAndAcceptIfPlaced(Order order, Instant now) {
        order.setPaymentStatus(PaymentStatus.SUCCEEDED);
        if (order.getStatus() == OrderStatus.PLACED) {
            order.setStatus(OrderStatus.ACCEPTED);
            order.setAcceptedAt(now);
            trackingEventRepository.save(new DeliveryTrackingEvent(
                    order,
                    null,
                    "PAYMENT_SUCCEEDED_ORDER_ACCEPTED",
                    OrderStatus.PLACED.name(),
                    OrderStatus.ACCEPTED.name(),
                    "{\"payment_status\":\"SUCCEEDED\"}",
                    now
            ));
        }
    }

    @Transactional(readOnly = true)
    public OrderDtos.OrderResponse getOrder(UserPrincipal principal, String orderId) {
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));

        enforceReadAccess(principal, order);
        return toOrderResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderDtos.OrderDetailResponse getOrderWithHistory(UserPrincipal principal, String orderId) {
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));
        enforceReadAccess(principal, order);

        List<OrderDtos.StatusEventResponse> history = trackingEventRepository
                .findByOrderIdOrderByCreatedAtAsc(orderId)
                .stream()
                .map(ev -> new OrderDtos.StatusEventResponse(
                        ev.getId(),
                        ev.getEventType(),
                        ev.getFromStatus(),
                        ev.getToStatus(),
                        ev.getRiderId(),
                        ev.getCreatedAt()
                ))
                .toList();

        return new OrderDtos.OrderDetailResponse(toOrderResponse(order), history);
    }

    @Transactional(readOnly = true)
    public Page<OrderDtos.OrderResponse> listOrders(UserPrincipal principal, OrderStatus statusFilter, Pageable pageable) {
        Page<Order> page = switch (principal.role()) {
            case CUSTOMER -> orderRepository.findByCustomerIdOrderByCreatedAtDesc(principal.actorId(), pageable);
            case RESTAURANT -> orderRepository.findByRestaurantIdOrderByCreatedAtDesc(principal.actorId(), pageable);
            case RIDER -> orderRepository.findByAssignedRiderIdOrderByCreatedAtDesc(principal.actorId(), pageable);
            case ADMIN -> statusFilter != null
                    ? orderRepository.findByStatusOrderByCreatedAtDesc(statusFilter, pageable)
                    : orderRepository.findAllByOrderByCreatedAtDesc(pageable);
        };
        return page.map(this::toOrderResponse);
    }

    private void enforceReadAccess(UserPrincipal principal, Order order) {
        if (principal.role() == Role.ADMIN) {
            return;
        }
        boolean allowed = switch (principal.role()) {
            case CUSTOMER -> order.getCustomer().getId().equals(principal.actorId());
            case RESTAURANT -> order.getRestaurant().getId().equals(principal.actorId());
            case RIDER -> order.getAssignedRider() != null
                    && order.getAssignedRider().getId().equals(principal.actorId());
            case ADMIN -> true;
        };
        if (!allowed) {
            throw new ForbiddenException("FORBIDDEN_ORDER_ACCESS", "You do not have access to this order");
        }
    }

    private void enforceActorOwnershipForOrderMutation(UserPrincipal principal, Order order, OrderStatus target) {
        if (principal.role() == Role.ADMIN) {
            return;
        }
        switch (principal.role()) {
            case CUSTOMER -> ownershipGuard.requireCustomerSelfOrAdmin(principal, order.getCustomer().getId());
            case RESTAURANT -> ownershipGuard.requireRestaurantSelfOrAdmin(principal, order.getRestaurant().getId());
            case RIDER -> {
                if (order.getAssignedRider() == null
                        || !order.getAssignedRider().getId().equals(principal.actorId())) {
                    throw new ForbiddenException("FORBIDDEN_NOT_ASSIGNED_RIDER",
                            "Only the assigned rider can transition order to " + target);
                }
            }
            case ADMIN -> {}
        }
    }

    private String normalizeIdempotencyKey(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        String trimmed = header.trim();
        if (trimmed.length() > 64) {
            throw new BadRequestException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key must be at most 64 characters");
        }
        return trimmed;
    }

    private String hashCreateRequest(OrderDtos.CreateOrderRequest request) {
        String canonicalItems = request.items().stream()
                .sorted(Comparator.comparing(OrderDtos.OrderItemRequest::menuItemId))
                .map(i -> i.menuItemId() + ":" + i.quantity())
                .collect(Collectors.joining(","));
        String raw = request.restaurantId() + "|" + canonicalItems + "|"
                + request.deliveryLat() + "|" + request.deliveryLng() + "|"
                + (request.deliveryAddress() == null ? "" : request.deliveryAddress().trim());
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String buildStatusMetadata(UserPrincipal principal, String reason) {
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("actor_role", principal.role().name());
            meta.put("actor_id", principal.actorId());
            if (reason != null && !reason.isBlank()) {
                meta.put("reason", reason.trim());
            }
            return objectMapper.writeValueAsString(meta);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }

    private String serializeOrder(OrderDtos.OrderResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize idempotent response", ex);
        }
    }

    private OrderDtos.OrderResponse deserializeOrder(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            if (node.isTextual()) {
                node = objectMapper.readTree(node.asText());
            }
            return objectMapper.treeToValue(node, OrderDtos.OrderResponse.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to read cached idempotent response", ex);
        }
    }

    public OrderDtos.OrderResponse toOrderResponse(Order order) {
        List<OrderDtos.OrderItemResponse> itemDtos = order.getItems().stream()
                .map(i -> new OrderDtos.OrderItemResponse(
                        i.getId(),
                        i.getMenuItem().getId(),
                        i.getItemNameSnapshot(),
                        i.getUnitPriceSnapshot(),
                        i.getQuantity(),
                        i.getLineTotal()
                ))
                .toList();

        return new OrderDtos.OrderResponse(
                order.getId(),
                order.getId(),
                order.getCustomer().getId(),
                order.getRestaurant().getId(),
                order.getRestaurant().getName(),
                order.getAssignedRider() != null ? order.getAssignedRider().getId() : null,
                order.getStatus(),
                order.getPaymentStatus(),
                order.getTotalAmount(),
                order.getCurrency(),
                order.getDeliveryLat(),
                order.getDeliveryLng(),
                order.getDeliveryAddress(),
                itemDtos,
                order.getAcceptedAt(),
                order.getReadyAt(),
                order.getPickedUpAt(),
                order.getDeliveredAt(),
                order.getCancelledAt(),
                order.getCancelReason(),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }
}
