package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.dispatch.repository.OutboxEventRepository;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.payment.service.WebhookSignatureVerifier;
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

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "tomato.payment.webhook-secret=whsec_phase7_integration_test")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase7PaymentWebhookIntegrationTest {

    private static final String SECRET = "whsec_phase7_integration_test";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private WebhookSignatureVerifier signatureVerifier;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void webhookSecurityAmountValidationIdempotencyAndOrderAcceptance() throws Exception {
        // Seed restaurant + customer
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riders\":0,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":28.6139,\"lng\":77.2090},\"rider_capacity\":2}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        String restId = eval.get("restaurants").get(0).get("id").asText();
        String restToken = eval.get("restaurants").get(0).get("token").asText();
        String custToken = eval.get("customers").get(0).get("token").asText();

        JsonNode menu = objectMapper.readTree(mockMvc.perform(get("/api/restaurants/" + restId + "/menu"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String itemId = menu.get(0).get("id").asText(); // 250.00 -> qty 2 = 500.00

        JsonNode order = objectMapper.readTree(mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "restaurant_id": "%s",
                                  "items": [ { "menu_item_id": "%s", "quantity": 2 } ],
                                  "delivery_lat": 28.62,
                                  "delivery_lng": 77.21
                                }
                                """.formatted(restId, itemId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total_amount").value(500.00))
                .andReturn().getResponse().getContentAsString());
        String orderId = order.get("id").asText();

        long nowSec = Instant.now().getEpochSecond();

        // 1. Missing signature -> 401
        String okJson = "{\"id\":\"payment_p7_001\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"" + orderId + "\",\"amount\":500}}";
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(okJson))
                .andExpect(status().isUnauthorized());

        // 2. Wrong signature -> 401 (does NOT block payment_p7_001 from later valid delivery)
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", "t=" + nowSec + ",v1=deadbeef")
                        .content(okJson))
                .andExpect(status().isUnauthorized());

        // 3. Replayed stale timestamp -> 401
        long staleSec = nowSec - 600;
        String staleSig = signatureVerifier.computeSignatureHex(SECRET, staleSec, okJson.getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", "t=" + staleSec + ",v1=" + staleSig)
                        .content(okJson))
                .andExpect(status().isUnauthorized());

        // 4. Valid signature with WRONG amount -> 400 PAYMENT_AMOUNT_MISMATCH, order stays PLACED/PENDING
        String wrongAmtJson = "{\"id\":\"payment_p7_bad_amt\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"" + orderId + "\",\"amount\":100}}";
        String wrongAmtSig = signatureVerifier.computeSignatureHex(SECRET, nowSec, wrongAmtJson.getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", "t=" + nowSec + ",v1=" + wrongAmtSig)
                        .content(wrongAmtJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAYMENT_AMOUNT_MISMATCH"));

        Order unchanged = orderRepository.findById(orderId).orElseThrow();
        assertThat(unchanged.getStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(unchanged.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);

        // 5. Valid signature + exact amount (500 == 500.00) -> 200 processed, order transitions PLACED -> ACCEPTED
        String validSig = signatureVerifier.computeSignatureHex(SECRET, nowSec, okJson.getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", "t=" + nowSec + ",v1=" + validSig)
                        .content(okJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("processed"))
                .andExpect(jsonPath("$.payment_status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.order_status").value("ACCEPTED"));

        // 6. Duplicate webhook delivery with valid signature -> 200 already_processed (idempotent)
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", "t=" + nowSec + ",v1=" + validSig)
                        .content(okJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("already_processed"));

        // Only ONE PAYMENT_SUCCEEDED outbox event was recorded
        assertThat(outboxEventRepository.findByAggregateIdOrderByIdAsc(orderId)).hasSize(1);

        // Restaurant can now mark ACCEPTED -> READY
        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + restToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));
    }
}
