package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.support.repository.SupportConversationRepository;
import com.tomato.live.support.repository.SupportMessageRepository;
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

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase11SupportIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrderRepository orderRepository;
    @Autowired private SupportConversationRepository conversationRepository;
    @Autowired private SupportMessageRepository messageRepository;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void supportAskUsesGroundedToolsEnforcesOwnershipAndClassifiesDelays() throws Exception {
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riders\":0,\"restaurants\":1,\"customers\":2,\"near\":{\"lat\":28.6139,\"lng\":77.2090},\"rider_capacity\":2}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        String restId = eval.get("restaurants").get(0).get("id").asText();
        String cust1Token = eval.get("customers").get(0).get("token").asText();
        String cust2Token = eval.get("customers").get(1).get("token").asText();

        JsonNode menu = objectMapper.readTree(mockMvc.perform(get("/api/restaurants/" + restId + "/menu"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        JsonNode order = objectMapper.readTree(mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + cust1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "restaurant_id": "%s",
                                  "items": [ { "menu_item_id": "%s", "quantity": 1 } ],
                                  "delivery_lat": 28.6250,
                                  "delivery_lng": 77.2180
                                }
                                """.formatted(restId, menu.get(0).get("id").asText())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        String orderId = order.get("id").asText();

        // Mark READY with no rider and waiting >2 min -> RIDER_UNAVAILABLE
        Order entity = orderRepository.findById(orderId).orElseThrow();
        entity.setPaymentStatus(PaymentStatus.SUCCEEDED);
        entity.setStatus(OrderStatus.READY);
        entity.setReadyAt(Instant.now().minusSeconds(5 * 60));
        entity.setDispatchAttempts(4);
        orderRepository.saveAndFlush(entity);

        // Customer 1 gets grounded answer with all 5 tools executed
        String respBody = mockMvc.perform(post("/api/support/ask")
                        .header("Authorization", "Bearer " + cust1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":\"" + orderId + "\",\"question\":\"Why is my order late?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.delay_category").value("RIDER_UNAVAILABLE"))
                .andExpect(jsonPath("$.tool_evidence.length()").value(5))
                .andReturn().getResponse().getContentAsString();

        JsonNode respJson = objectMapper.readTree(respBody);
        assertThat(respJson.get("answer").asText()).contains("READY").contains("RIDER_UNAVAILABLE");
        String convId = respJson.get("conversation_id").asText();
        assertThat(conversationRepository.findById(convId)).isPresent();
        assertThat(messageRepository.findByConversationIdOrderByCreatedAtAsc(convId)).hasSize(2);

        // Customer 2 cannot ask about Customer 1's order (403)
        mockMvc.perform(post("/api/support/ask")
                        .header("Authorization", "Bearer " + cust2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":\"" + orderId + "\",\"question\":\"Where is it?\"}"))
                .andExpect(status().isForbidden());

        // Customer cannot access /api/admin/overview (403)
        mockMvc.perform(get("/api/admin/overview")
                        .header("Authorization", "Bearer " + cust1Token))
                .andExpect(status().isForbidden());
    }
}
