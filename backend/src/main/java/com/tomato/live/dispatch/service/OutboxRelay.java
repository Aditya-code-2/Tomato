package com.tomato.live.dispatch.service;

import com.tomato.live.dispatch.config.RabbitMqDispatchConfig;
import com.tomato.live.dispatch.dto.DispatchDtos;
import com.tomato.live.dispatch.entity.OutboxEvent;
import com.tomato.live.dispatch.entity.OutboxStatus;
import com.tomato.live.dispatch.repository.OutboxEventRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Relays committed outbox_events from MySQL/MariaDB to RabbitMQ.
 * Auto-detects SKIP LOCKED support (MySQL 8.0+ / MariaDB 10.6+) and falls back
 * cleanly to FOR UPDATE on older MariaDB 10.4.x instances.
 */
@Service
@ConditionalOnProperty(prefix = "tomato.dispatch.amqp", name = "enabled", havingValue = "true")
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH_SIZE = 25;
    private static final int MAX_RETRIES = 10;
    private static final Set<String> DISPATCH_EVENTS = Set.of("ORDER_READY", "ORDER_DISPATCH_RETRY");

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;
    private final Clock clock;
    private volatile boolean supportsSkipLocked = true;

    public OutboxRelay(OutboxEventRepository outboxEventRepository,
                       RabbitTemplate rabbitTemplate,
                       JdbcTemplate jdbcTemplate,
                       DataSource dataSource,
                       Clock clock) {
        this.outboxEventRepository = outboxEventRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.clock = clock;
    }

    @PostConstruct
    void detectSkipLockedSupport() {
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            String product = meta.getDatabaseProductName() == null ? "" : meta.getDatabaseProductName().toLowerCase();
            String version = meta.getDatabaseProductVersion() == null ? "" : meta.getDatabaseProductVersion().toLowerCase();
            int major = meta.getDatabaseMajorVersion();
            int minor = meta.getDatabaseMinorVersion();

            boolean isMariaDb = product.contains("mariadb") || version.contains("mariadb");
            boolean isTiDb = product.contains("tidb") || version.contains("tidb");
            if (isTiDb) {
                // TiDB reports MySQL 8.0 metadata but does not support FOR UPDATE SKIP LOCKED.
                supportsSkipLocked = false;
            } else if (isMariaDb) {
                supportsSkipLocked = major > 10 || (major == 10 && minor >= 6);
            } else if (product.contains("mysql")) {
                supportsSkipLocked = major >= 8;
            } else {
                supportsSkipLocked = false;
            }
            log.info("OutboxRelay detected DB='{} {}', supportsSkipLocked={}",
                    meta.getDatabaseProductName(), meta.getDatabaseProductVersion(), supportsSkipLocked);
        } catch (Exception ex) {
            supportsSkipLocked = false;
            log.warn("Could not detect SKIP LOCKED support, falling back to FOR UPDATE: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${tomato.dispatch.outbox-poll-ms:500}")
    @Transactional
    public void relayPendingEvents() {
        Instant now = clock.instant();
        List<Long> ids;
        try {
            String lockClause = supportsSkipLocked ? "FOR UPDATE SKIP LOCKED" : "FOR UPDATE";
            String sql = "SELECT id FROM outbox_events WHERE status = 'PENDING' AND available_at <= ? ORDER BY id ASC LIMIT ? " + lockClause;
            ids = jdbcTemplate.queryForList(sql, Long.class, Timestamp.from(now), BATCH_SIZE);
        } catch (RuntimeException ex) {
            log.warn("Outbox claim skipped: {}", ex.getMessage());
            return;
        }
        if (ids.isEmpty()) {
            return;
        }

        List<OutboxEvent> batch = outboxEventRepository.findAllById(ids);
        for (OutboxEvent event : batch) {
            try {
                if (DISPATCH_EVENTS.contains(event.getEventType())) {
                    DispatchDtos.DispatchMessage msg = new DispatchDtos.DispatchMessage(
                            event.getAggregateId(),
                            event.getEventKey(),
                            event.getRetryCount() + 1
                    );
                    rabbitTemplate.convertAndSend(
                            RabbitMqDispatchConfig.EXCHANGE,
                            RabbitMqDispatchConfig.RK_ORDER_READY,
                            msg
                    );
                }
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(now);
            } catch (RuntimeException ex) {
                int attempts = event.getRetryCount() + 1;
                event.setRetryCount(attempts);
                if (attempts >= MAX_RETRIES) {
                    event.setStatus(OutboxStatus.FAILED);
                    log.error("Outbox event {} marked FAILED after {} retries: {}",
                            event.getId(), attempts, ex.getMessage());
                } else {
                    long backoffSec = Math.min(60, 1L << Math.min(attempts, 5));
                    event.setAvailableAt(now.plusSeconds(backoffSec));
                    log.warn("Outbox event {} publish failed (attempt {}), retrying in {}s: {}",
                            event.getId(), attempts, backoffSec, ex.getMessage());
                }
            }
        }
        outboxEventRepository.saveAll(batch);
    }
}
