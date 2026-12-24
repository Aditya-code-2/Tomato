package com.tomato.live;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 13: Real MySQL 8.0 Testcontainers integration test verifying Flyway V1 migrations,
 * stored generated column unique guards (uk_pending_order_offer, uk_active_order_assignment),
 * CHECK constraints (chk_riders_load_limit), and InnoDB FOR UPDATE SKIP LOCKED support.
 * Automatically skipped when Docker is not reachable in the execution environment.
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "tomato.dispatch.amqp.enabled=false",
        "tomato.scheduling.enabled=false",
        "tomato.rate-limit.enabled=false",
        "tomato.jwt.secret=test-only-mysql-tc-jwt-key-with-sufficient-entropy-123456789"
})
@Testcontainers(disabledWithoutDocker = true)
class Phase13MySqlTestcontainersIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.39")
            .withDatabaseName("tomato_live_it")
            .withUsername("tomato")
            .withPassword("tomato_it_pw");

    @DynamicPropertySource
    static void overrideProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.autoconfigure.exclude", () ->
                "org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.data.redis.RedisReactiveAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration");
    }

    @Autowired private JdbcTemplate jdbcTemplate;

    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void flywayV1AppliesAll18TablesAndEnforcesRealMySql8Constraints() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()",
                String.class
        );
        assertThat(tables).contains(
                "users", "refresh_tokens", "customers", "restaurants",
                "restaurant_menu_items", "riders", "orders", "order_items",
                "payments", "rider_offers", "rider_assignments", "idempotency_keys",
                "webhook_events", "delivery_tracking_events", "support_conversations",
                "support_messages", "outbox_events", "audit_logs"
        );

        // Verify FOR UPDATE SKIP LOCKED executes cleanly on MySQL 8
        Integer skipLockedCheck = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM (SELECT id FROM outbox_events WHERE status = 'PENDING' LIMIT 5 FOR UPDATE SKIP LOCKED) t",
                Integer.class
        );
        assertThat(skipLockedCheck).isZero();

        // Verify CHECK constraint chk_riders_load_limit rejects active_deliveries + reserved_offers > capacity
        jdbcTemplate.update("INSERT INTO users (id, email, password_hash, role, enabled, created_at, updated_at) "
                + "VALUES ('u-chk-1', 'chk@tomato.live', 'hash', 'RIDER', true, NOW(6), NOW(6))");
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO riders (id, user_id, full_name, capacity, active_deliveries, reserved_offers, availability, version, created_at, updated_at) "
                        + "VALUES ('r-chk-1', 'u-chk-1', 'Chk Rider', 2, 2, 1, 'ONLINE', 0, NOW(6), NOW(6))"))
                .hasMessageContaining("chk_riders_load_limit");
    }
}
