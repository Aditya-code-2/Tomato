package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.entity.RiderAvailability;
import com.tomato.live.rider.repository.RiderRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase5IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RiderRepository riderRepository;

    @MockBean
    private RedisGeoService redisGeoService;

    @MockBean
    private StringRedisTemplate stringRedisTemplate;

    @MockBean
    private RedisConnectionFactory redisConnectionFactory;

    @MockBean
    private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void healthAndOpenApiEndpointsAreAccessible() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Tomato Live API"));

        mockMvc.perform(get("/docs"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void productionAuthFlowRefreshRotationAndRiderStartsOffline() throws Exception {
        clearInvocations(redisGeoService);

        String registerRiderBody = """
                {
                  "email": "prod.rider@tomato.test",
                  "password": "StrongPassword123!",
                  "fullName": "Prod Rider",
                  "role": "RIDER",
                  "capacity": 2
                }
                """;

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRiderBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("RIDER"))
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String riderId = regJson.get("user").get("actorId").asText();
        String accessToken = regJson.get("accessToken").asText();
        String refreshToken1 = regJson.get("refreshToken").asText();

        // Production rider MUST start OFFLINE with no coordinates and MUST NOT seed Redis GEO
        Rider saved = riderRepository.findById(riderId).orElseThrow();
        assertThat(saved.getAvailability()).isEqualTo(RiderAvailability.OFFLINE);
        assertThat(saved.getLastKnownLat()).isNull();
        assertThat(saved.getLastSeenAt()).isNull();
        verifyNoInteractions(redisGeoService);

        // /api/auth/me requires valid JWT
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actorId").value(riderId))
                .andExpect(jsonPath("$.role").value("RIDER"));

        // Non-ADMIN role cannot scrape Prometheus metrics (403 Forbidden)
        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());

        // Duplicate email returns 409
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRiderBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_EXISTS"));

        // Refresh rotates token
        MvcResult refreshResult = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken1 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();
        String refreshToken2 = objectMapper.readTree(refreshResult.getResponse().getContentAsString())
                .get("refreshToken").asText();
        assertThat(refreshToken2).isNotEqualTo(refreshToken1);

        // Reusing revoked refresh token triggers reuse detection and kills the family
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken1 + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_REUSED"));

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken2 + "\"}"))
                .andExpect(status().isUnauthorized());

        // Self-registering ADMIN is blocked
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "evil.admin@tomato.test",
                                  "password": "StrongPassword123!",
                                  "fullName": "Evil",
                                  "role": "ADMIN"
                                }
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void evalActorsSeedsOnlineRidersWithRandomizedRedisGeoCoordinates() throws Exception {
        clearInvocations(redisGeoService);

        String evalRequest = """
                {
                  "riders": 5,
                  "restaurants": 2,
                  "customers": 3,
                  "near": {
                    "lat": 28.6139,
                    "lng": 77.2090
                  },
                  "rider_capacity": 3
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(evalRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riders.length()").value(5))
                .andExpect(jsonPath("$.restaurants.length()").value(2))
                .andExpect(jsonPath("$.customers.length()").value(3))
                .andExpect(jsonPath("$.riders[0].capacity").value(3))
                .andExpect(jsonPath("$.riders[0].token").isNotEmpty())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());

        ArgumentCaptor<Double> latCaptor = ArgumentCaptor.forClass(Double.class);
        ArgumentCaptor<Double> lngCaptor = ArgumentCaptor.forClass(Double.class);
        verify(redisGeoService, times(5)).updateRiderLocation(
                any(String.class),
                latCaptor.capture(),
                lngCaptor.capture(),
                eq(3),
                any(Instant.class),
                eq("EVAL_SEED")
        );

        // Coordinates must be distinct (randomized jitter)
        List<Double> lats = latCaptor.getAllValues();
        assertThat(lats).doesNotHaveDuplicates();

        // DB riders created via eval start ONLINE with populated coords and timestamp
        String firstRiderId = json.get("riders").get(0).get("id").asText();
        String firstRiderToken = json.get("riders").get(0).get("token").asText();
        Rider evalRider = riderRepository.findById(firstRiderId).orElseThrow();
        assertThat(evalRider.getAvailability()).isEqualTo(RiderAvailability.ONLINE);
        assertThat(evalRider.getCapacity()).isEqualTo(3);
        assertThat(evalRider.getLastKnownLat()).isNotNull();
        assertThat(evalRider.getLastSeenAt()).isNotNull();

        // Eval JWT authenticates directly
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + firstRiderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actorId").value(firstRiderId))
                .andExpect(jsonPath("$.role").value("RIDER"));
    }
}
