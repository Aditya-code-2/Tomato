package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.dispatch.entity.OutboxEvent;
import com.tomato.live.dispatch.repository.OutboxEventRepository;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.payment.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase6OrderIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrderRepository orderRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void rootEndpointIsPublic() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("tomato-live"))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.docs").value("/docs"));
    }

    @Test
    void fullOrderLifecycleIdempotencyOwnershipAndOutbox() throws Exception {
        // Seed 1 restaurant, 2 customers via eval hook (restaurant gets default menu items automatically)
        String evalPayload = """
                {
                  "riders": 1,
                  "restaurants": 1,
                  "customers": 2,
                  "near": { "lat": 28.6139, "lng": 77.2090 },
                  "rider_capacity": 2
                }
                """;
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(evalPayload))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        String restId = eval.get("restaurants").get(0).get("id").asText();
        String restToken = eval.get("restaurants").get(0).get("token").asText();
        String cust1Token = eval.get("customers").get(0).get("token").asText();
        String cust2Token = eval.get("customers").get(1).get("token").asText();

        // Fetch restaurant menu (public endpoint)
        JsonNode menu = objectMapper.readTree(mockMvc.perform(get("/api/restaurants/" + restId + "/menu"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(menu.size()).isGreaterThanOrEqualTo(2);

        String item1Id = menu.get(0).get("id").asText();
        String item2Id = menu.get(1).get("id").asText();

        // Place order with Idempotency-Key
        String createBody = """
                {
                  "restaurant_id": "%s",
                  "items": [
                    { "menu_item_id": "%s", "quantity": 2 },
                    { "menu_item_id": "%s", "quantity": 1 }
                  ],
                  "delivery_lat": 28.6200,
                  "delivery_lng": 77.2150,
                  "delivery_address": "Connaught Place, Delhi"
                }
                """.formatted(restId, item1Id, item2Id);

        MvcResult firstCreate = mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + cust1Token)
                        .header("Idempotency-Key", "idem-phase6-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.payment_status").value("PENDING"))
                .andReturn();

        JsonNode orderJson = objectMapper.readTree(firstCreate.getResponse().getContentAsString());
        String orderId = orderJson.get("id").asText();
        assertThat(orderJson.get("total_amount").decimalValue()).isPositive();
        assertThat(paymentRepository.findByOrderIdOrderByCreatedAtDesc(orderId)).hasSize(1);

        // Retry with SAME Idempotency-Key + SAME payload -> replays exact same order (no duplicate)
        String replayBody = mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + cust1Token)
                        .header("Idempotency-Key", "idem-phase6-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(replayBody).get("id").asText()).isEqualTo(orderId);

        // Retry with SAME Idempotency-Key + DIFFERENT payload -> 409 conflict
        String differentBody = createBody.replace("\"quantity\": 2", "\"quantity\": 5");
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + cust1Token)
                        .header("Idempotency-Key", "idem-phase6-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(differentBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD"));

        // Customer 2 cannot read Customer 1's order (IDOR guard)
        mockMvc.perform(get("/api/orders/" + orderId)
                        .header("Authorization", "Bearer " + cust2Token))
                .andExpect(status().isForbidden());

        // Restaurant cannot ACCEPT before payment succeeds
        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + restToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACCEPTED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_REQUIRED"));

        // Simulate verified payment success (Phase 7 webhook will do this securely via HMAC)
        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setPaymentStatus(PaymentStatus.SUCCEEDED);
        orderRepository.saveAndFlush(order);

        // Now PLACED -> ACCEPTED succeeds
        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + restToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACCEPTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        // ACCEPTED -> READY succeeds and writes ORDER_READY outbox event atomically
        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + restToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));

        List<OutboxEvent> outbox = outboxEventRepository.findByAggregateIdOrderByIdAsc(orderId);
        assertThat(outbox).hasSize(1);
        assertThat(outbox.get(0).getEventType()).isEqualTo("ORDER_READY");

        // Restaurant is forbidden from marking DELIVERED (RBAC enforced before state probing)
        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + restToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_STATUS_TRANSITION"));

        // Illegal backward transition READY -> ACCEPTED by authorized RESTAURANT rejected with 409
        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + restToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACCEPTED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        // Customer cannot cancel READY order
        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + cust1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isForbidden());

        // History endpoint returns chronological transitions
        mockMvc.perform(get("/api/orders/" + orderId + "/history")
                        .header("Authorization", "Bearer " + cust1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value(OrderStatus.READY.name()))
                .andExpect(jsonPath("$.history.length()").value(3));
    }
}
