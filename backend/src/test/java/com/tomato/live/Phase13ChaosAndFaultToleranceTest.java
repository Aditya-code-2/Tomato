package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.dispatch.entity.OfferStatus;
import com.tomato.live.dispatch.entity.RiderOffer;
import com.tomato.live.dispatch.repository.RiderOfferRepository;
import com.tomato.live.dispatch.service.DispatchService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.payment.service.WebhookSignatureVerifier;
import com.tomato.live.rider.dto.RiderLocationDtos;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import com.tomato.live.rider.service.RiderLocationService;
import com.tomato.live.tracking.service.TrackingEventPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 13: Chaos, partial-outage & security abuse resilience tests.
 */
@SpringBootTest(properties = "tomato.payment.webhook-secret=whsec_phase13_chaos_test")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase13ChaosAndFaultToleranceTest {

    private static final String SECRET = "whsec_phase13_chaos_test";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DispatchService dispatchService;
    @Autowired private RiderLocationService riderLocationService;
    @Autowired private WebhookSignatureVerifier signatureVerifier;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RiderRepository riderRepository;
    @Autowired private RiderOfferRepository offerRepository;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;
    @MockBean private TrackingEventPublisher trackingEventPublisher;

    @Test
    @SuppressWarnings("unchecked")
    void dispatchStillSucceedsSafelyWhenRedisLockIsDown() throws Exception {
        Fixture f = createReadyOrderWithRider();

        // Simulate Redis lock outage
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), anyString(), any()))
                .thenThrow(new RedisConnectionFailureException("Simulated Redis lock outage"));

        when(redisGeoService.findNearbyFreshRiders(anyDouble(), anyDouble(), anyDouble(), anyInt()))
                .thenReturn(List.of(new RedisGeoService.NearbyRider(
                        f.riderId,
                        0.4,
                        new RedisGeoService.RiderPresenceSnapshot(f.riderId, 28.614, 77.209, Instant.now(), true, true, 2, "EVAL_SEED")
                )));

        Optional<RiderOffer> offer = dispatchService.dispatchOrder(f.orderId);
        assertThat(offer).isPresent();

        // Replaying the same message 5x must remain strictly idempotent even without Redis locks
        for (int i = 0; i < 5; i++) {
            assertThat(dispatchService.dispatchOrder(f.orderId)).isEmpty();
        }
        assertThat(offerRepository.findByOrderIdAndStatus(f.orderId, OfferStatus.PENDING)).hasSize(1);
        Rider rider = riderRepository.findById(f.riderId).orElseThrow();
        assertThat(rider.getReservedOffers()).isEqualTo(1);
    }

    @Test
    void dispatchWithRedisGeoOutageLeavesOrderCleanWithoutOrphanReservations() throws Exception {
        Fixture f = createReadyOrderWithRider();

        when(redisGeoService.findNearbyFreshRiders(anyDouble(), anyDouble(), anyDouble(), anyInt()))
                .thenThrow(new RedisConnectionFailureException("Simulated Redis GEO outage"));

        assertThatThrownBy(() -> dispatchService.dispatchOrder(f.orderId))
                .isInstanceOf(RedisConnectionFailureException.class);

        // Transaction rolled back cleanly: zero offers, zero reservations, order still READY
        assertThat(offerRepository.findByOrderIdAndStatus(f.orderId, OfferStatus.PENDING)).isEmpty();
        Order order = orderRepository.findById(f.orderId).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.READY);
        assertThat(order.getAssignedRider()).isNull();
        Rider rider = riderRepository.findById(f.riderId).orElseThrow();
        assertThat(rider.getReservedOffers()).isEqualTo(0);
    }

    @Test
    void gpsPingSucceedsEvenWhenTrackingPubSubFails() throws Exception {
        Fixture f = createReadyOrderWithRider();
        UserPrincipal riderPrincipal = new UserPrincipal("u-gps", f.riderId, "gps@test.com", Role.RIDER);

        when(redisGeoService.getLastSeenTimestampMs(f.riderId)).thenReturn(null);
        when(redisGeoService.getCachedCapacity(f.riderId)).thenReturn(2);
        doThrow(new RedisConnectionFailureException("Simulated Pub/Sub outage"))
                .when(trackingEventPublisher).publish(any());

        RiderLocationDtos.LocationUpdateResponse res = riderLocationService.updateLocation(
                riderPrincipal,
                f.riderId,
                new RiderLocationDtos.LocationUpdateRequest(28.615, 77.210, Instant.now(), 24.0, null)
        );

        assertThat(res.accepted()).isTrue();
        assertThat(res.online()).isTrue();
    }

    @Test
    void malformedAndTamperedWebhookSignaturesAreRejectedWith401() throws Exception {
        String raw = "{\"id\":\"pay_tamper\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"ord_x\",\"amount\":500}}";
        long now = Instant.now().getEpochSecond();
        String goodSig = signatureVerifier.computeSignatureHex(SECRET, now, raw.getBytes(StandardCharsets.UTF_8));

        // 1. Tampered single whitespace byte breaks HMAC over raw body
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", "t=" + now + ",v1=" + goodSig)
                        .content(raw + " "))
                .andExpect(status().isUnauthorized());

        // 2. Malformed header format
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", "invalid-format")
                        .content(raw))
                .andExpect(status().isUnauthorized());

        // 3. Future timestamp outside replay window
        long future = now + 900;
        String futureSig = signatureVerifier.computeSignatureHex(SECRET, future, raw.getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", "t=" + future + ",v1=" + futureSig)
                        .content(raw))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshTokenReuseTriggersFamilyRevocationAndRejectsBothTokens() throws Exception {
        String email = "reuse-" + UUID.randomUUID().toString().substring(0, 8) + "@tomato.live";
        JsonNode reg = objectMapper.readTree(mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "StrongPassword!123",
                                  "fullName": "Reuse Test",
                                  "role": "CUSTOMER"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        String rt1 = reg.get("refreshToken").asText();

        // Legitimate rotation rt1 -> rt2
        JsonNode rotated = objectMapper.readTree(mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + rt1 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString());
        String rt2 = rotated.get("refreshToken").asText();

        // Replay stolen old token rt1 -> 401 AND revokes entire family
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + rt1 + "\"}"))
                .andExpect(status().isUnauthorized());

        // Even the newer rt2 must now be rejected!
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + rt2 + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    private Fixture createReadyOrderWithRider() throws Exception {
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riders\":1,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":28.6139,\"lng\":77.2090},\"rider_capacity\":2}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        String riderId = eval.get("riders").get(0).get("id").asText();
        String restId = eval.get("restaurants").get(0).get("id").asText();
        String custToken = eval.get("customers").get(0).get("token").asText();

        JsonNode menu = objectMapper.readTree(mockMvc.perform(get("/api/restaurants/" + restId + "/menu"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String itemId = menu.get(0).get("id").asText();

        JsonNode o = objectMapper.readTree(mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + custToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "restaurant_id": "%s",
                                  "items": [ { "menu_item_id": "%s", "quantity": 1 } ],
                                  "delivery_lat": 28.62,
                                  "delivery_lng": 77.21
                                }
                                """.formatted(restId, itemId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        String orderId = o.get("id").asText();
        Order entity = orderRepository.findById(orderId).orElseThrow();
        entity.setPaymentStatus(PaymentStatus.SUCCEEDED);
        entity.setStatus(OrderStatus.READY);
        entity.setReadyAt(Instant.now());
        orderRepository.saveAndFlush(entity);

        return new Fixture(riderId, orderId);
    }

    private record Fixture(String riderId, String orderId) {}
}
