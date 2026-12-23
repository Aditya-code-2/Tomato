package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.config.redis.RedisGeoService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase8RiderLocationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void riderLocationEndpointValidatesOwnershipCoordsAndTimestamp() throws Exception {
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riders\":2,\"restaurants\":0,\"customers\":0,\"near\":{\"lat\":28.6139,\"lng\":77.2090},\"rider_capacity\":2}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        String r1Id = eval.get("riders").get(0).get("id").asText();
        String r1Token = eval.get("riders").get(0).get("token").asText();
        String r2Token = eval.get("riders").get(1).get("token").asText();

        clearInvocations(redisGeoService);
        when(redisGeoService.getCachedCapacity(r1Id)).thenReturn(2);
        when(redisGeoService.getLastSeenTimestampMs(r1Id)).thenReturn(null);

        // Valid ping succeeds
        mockMvc.perform(post("/api/riders/" + r1Id + "/location")
                        .header("Authorization", "Bearer " + r1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lat\":28.6150,\"lng\":77.2100,\"timestamp\":\"" + Instant.now() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.online").value(true));

        verify(redisGeoService).updateRiderLocation(eq(r1Id), eq(28.6150), eq(77.2100), eq(2), any(Instant.class), eq("GPS"));

        // Rider 2 cannot spoof Rider 1's location (403)
        mockMvc.perform(post("/api/riders/" + r1Id + "/location")
                        .header("Authorization", "Bearer " + r2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lat\":28.6150,\"lng\":77.2100}"))
                .andExpect(status().isForbidden());

        // Invalid latitude rejected (400)
        mockMvc.perform(post("/api/riders/" + r1Id + "/location")
                        .header("Authorization", "Bearer " + r1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lat\":120.0,\"lng\":77.2100}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_COORDINATES"));

        // Stale timestamp (>60s old) rejected (400)
        mockMvc.perform(post("/api/riders/" + r1Id + "/location")
                        .header("Authorization", "Bearer " + r1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lat\":28.6150,\"lng\":77.2100,\"timestamp\":\"" + Instant.now().minusSeconds(120) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("STALE_LOCATION_TIMESTAMP"));
    }
}
