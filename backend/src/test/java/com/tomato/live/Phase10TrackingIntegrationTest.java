package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.OrderRepository;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase10TrackingIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrderRepository orderRepository;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void trackingSnapshotOwnershipAndSseStreamStart() throws Exception {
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

        Order o = orderRepository.findById(orderId).orElseThrow();
        o.setPaymentStatus(PaymentStatus.SUCCEEDED);
        o.setStatus(OrderStatus.READY);
        o.setReadyAt(Instant.now());
        orderRepository.saveAndFlush(o);

        // Snapshot reports honest AWAITING_RIDER with null rider_location
        mockMvc.perform(get("/api/orders/" + orderId + "/tracking-snapshot")
                        .header("Authorization", "Bearer " + cust1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.eta.eta_status").value("AWAITING_RIDER"))
                .andExpect(jsonPath("$.eta.eta_seconds").isEmpty())
                .andExpect(jsonPath("$.rider_location").isEmpty());

        // Customer 2 blocked (403)
        mockMvc.perform(get("/api/orders/" + orderId + "/tracking-snapshot")
                        .header("Authorization", "Bearer " + cust2Token))
                .andExpect(status().isForbidden());

        // Unauthenticated SSE without ticket -> 401
        mockMvc.perform(get("/api/orders/" + orderId + "/track"))
                .andExpect(status().isUnauthorized());

        // Authenticated SSE opens async stream cleanly
        mockMvc.perform(get("/api/orders/" + orderId + "/track")
                        .header("Authorization", "Bearer " + cust1Token)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andExpect(status().isOk());
    }
}
