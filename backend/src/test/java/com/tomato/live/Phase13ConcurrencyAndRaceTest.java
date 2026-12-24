package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.ConflictException;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.dispatch.entity.OfferStatus;
import com.tomato.live.dispatch.entity.RiderOffer;
import com.tomato.live.dispatch.repository.OutboxEventRepository;
import com.tomato.live.dispatch.repository.RiderAssignmentRepository;
import com.tomato.live.dispatch.repository.RiderOfferRepository;
import com.tomato.live.dispatch.service.DispatchService;
import com.tomato.live.dispatch.service.OfferService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.payment.service.PaymentService;
import com.tomato.live.payment.service.WebhookSignatureVerifier;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 13: Hard concurrency & race-condition verification across dispatch,
 * offer acceptance/expiry, rider capacity, payment webhooks, order idempotency,
 * and cross-actor authorization boundaries.
 */
@SpringBootTest(properties = "tomato.payment.webhook-secret=whsec_phase13_race_test")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase13ConcurrencyAndRaceTest {

    private static final String WEBHOOK_SECRET = "whsec_phase13_race_test";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DispatchService dispatchService;
    @Autowired private OfferService offerService;
    @Autowired private PaymentService paymentService;
    @Autowired private WebhookSignatureVerifier signatureVerifier;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RiderRepository riderRepository;
    @Autowired private RiderOfferRepository offerRepository;
    @Autowired private RiderAssignmentRepository assignmentRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void acceptVsExpireRaceIsStrictlyMutuallyExclusive() throws Exception {
        Fixture f = createActorsAndReadyOrders(1, 1, 2);
        stubNearbyRiders(f.riderIds, f.riderCaps);

        RiderOffer offer = dispatchService.dispatchOrder(f.orderIds.get(0)).orElseThrow();
        String riderId = offer.getRider().getId();
        UserPrincipal riderPrincipal = new UserPrincipal("u-exp-race", riderId, "r@test.com", Role.RIDER);

        // Set expiry 1 second in the past so BOTH expireOffer and acceptOffer contend on the same DB row
        jdbcTemplate.update("UPDATE rider_offers SET expires_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), offer.getId());

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger acceptedCount = new AtomicInteger();
        AtomicInteger expiredCount = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < 4; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    offerService.acceptOffer(riderPrincipal, riderId, offer.getId());
                    acceptedCount.incrementAndGet();
                } catch (ConflictException | CannotAcquireLockException ignored) {
                }
                return null;
            }));
        }
        for (int i = 0; i < 4; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    if (offerService.expireOffer(offer.getId())) {
                        expiredCount.incrementAndGet();
                    }
                } catch (PessimisticLockingFailureException ignored) {
                }
                return null;
            }));
        }

        start.countDown();
        for (Future<?> ft : futures) {
            ft.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        // Since expires_at is already past due, accept MUST lose and expire wins at most once
        assertThat(acceptedCount.get()).isEqualTo(0);
        assertThat(expiredCount.get()).isEqualTo(1);
        assertThat(assignmentRepository.findActiveByOrderId(f.orderIds.get(0))).isEmpty();

        Rider rider = riderRepository.findById(riderId).orElseThrow();
        assertThat(rider.getReservedOffers()).isEqualTo(0);
        assertThat(rider.getActiveDeliveries()).isEqualTo(0);
    }

    @Test
    void twelveConcurrentOrdersNeverBreachSingleRiderCapacityOfTwo() throws Exception {
        Fixture f = createActorsAndReadyOrders(12, 1, 2);
        stubNearbyRiders(f.riderIds, f.riderCaps);

        ExecutorService pool = Executors.newFixedThreadPool(12);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger offersIssued = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        for (String orderId : f.orderIds) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    Optional<RiderOffer> offer = dispatchService.dispatchOrder(orderId);
                    if (offer.isPresent()) {
                        offersIssued.incrementAndGet();
                    }
                } catch (PessimisticLockingFailureException ignored) {
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> ft : futures) {
            ft.get(20, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        Rider rider = riderRepository.findById(f.riderIds.get(0)).orElseThrow();
        assertThat(offersIssued.get()).isLessThanOrEqualTo(2);
        assertThat(rider.getReservedOffers()).isEqualTo(offersIssued.get());
        assertThat(rider.getActiveDeliveries() + rider.getReservedOffers()).isLessThanOrEqualTo(2);
        assertThat(rider.getReservedOffers()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void eightConcurrentDuplicatePaymentWebhooksProcessExactlyOnce() throws Exception {
        Fixture f = createActorsAndPlacedOrder();
        String orderId = f.orderIds.get(0);
        String eventId = "pay_race_" + UUID.randomUUID().toString().substring(0, 8);

        String rawJson = "{\"id\":\"" + eventId + "\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"" + orderId + "\",\"amount\":250}}";
        byte[] rawBytes = rawJson.getBytes(StandardCharsets.UTF_8);
        long nowSec = Instant.now().getEpochSecond();
        String sig = "t=" + nowSec + ",v1=" + signatureVerifier.computeSignatureHex(WEBHOOK_SECRET, nowSec, rawBytes);

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger processed = new AtomicInteger();
        AtomicInteger alreadyProcessed = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    var ack = paymentService.processWebhook(sig, rawBytes);
                    if ("processed".equals(ack.status())) {
                        processed.incrementAndGet();
                    } else if ("already_processed".equals(ack.status())) {
                        alreadyProcessed.incrementAndGet();
                    }
                } catch (PessimisticLockingFailureException ignored) {
                    alreadyProcessed.incrementAndGet();
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> ft : futures) {
            ft.get(20, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(processed.get()).isEqualTo(1);
        assertThat(processed.get() + alreadyProcessed.get()).isEqualTo(threads);

        Order order = orderRepository.findById(orderId).orElseThrow();
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.ACCEPTED);

        long paymentEvents = outboxEventRepository.findByAggregateIdOrderByIdAsc(orderId).stream()
                .filter(e -> "PAYMENT_SUCCEEDED".equals(e.getEventType()))
                .count();
        assertThat(paymentEvents).isEqualTo(1);
    }

    @Test
    void concurrentDuplicateOrderCreationWithSameIdempotencyKeyCreatesSingleRow() throws Exception {
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riders\":0,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":28.6139,\"lng\":77.2090},\"rider_capacity\":2}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        String restId = eval.get("restaurants").get(0).get("id").asText();
        String custToken = eval.get("customers").get(0).get("token").asText();
        JsonNode menu = objectMapper.readTree(mockMvc.perform(get("/api/restaurants/" + restId + "/menu"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String itemId = menu.get(0).get("id").asText();

        String idemKey = "idem-race-" + UUID.randomUUID();
        String body = """
                {
                  "restaurant_id": "%s",
                  "items": [ { "menu_item_id": "%s", "quantity": 1 } ],
                  "delivery_lat": 28.62,
                  "delivery_lng": 77.21
                }
                """.formatted(restId, itemId);

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return mockMvc.perform(post("/api/orders")
                                .header("Authorization", "Bearer " + custToken)
                                .header("Idempotency-Key", idemKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn();
            }));
        }
        start.countDown();

        Set<String> returnedIds = new HashSet<>();
        int successCount = 0;
        for (Future<MvcResult> ft : futures) {
            MvcResult res = ft.get(20, TimeUnit.SECONDS);
            int code = res.getResponse().getStatus();
            if (code == 200 || code == 201) {
                successCount++;
                JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
                returnedIds.add(json.get("id").asText());
            } else {
                // Concurrent in-flight replay can legitimately return 409 Conflict
                assertThat(code).isIn(409);
            }
        }
        pool.shutdownNow();

        assertThat(successCount).isGreaterThanOrEqualTo(1);
        assertThat(returnedIds).hasSize(1);
        String singleOrderId = returnedIds.iterator().next();
        assertThat(orderRepository.findById(singleOrderId)).isPresent();
    }

    @Test
    void roleOwnershipAndCrossActorAuthorizationBoundariesAreEnforced() throws Exception {
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riders\":2,\"restaurants\":1,\"customers\":2,\"near\":{\"lat\":28.6139,\"lng\":77.2090},\"rider_capacity\":2}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        String restId = eval.get("restaurants").get(0).get("id").asText();
        String restToken = eval.get("restaurants").get(0).get("token").asText();
        String custAToken = eval.get("customers").get(0).get("token").asText();
        String custBToken = eval.get("customers").get(1).get("token").asText();
        String riderAId = eval.get("riders").get(0).get("id").asText();
        String riderBToken = eval.get("riders").get(1).get("token").asText();

        JsonNode menu = objectMapper.readTree(mockMvc.perform(get("/api/restaurants/" + restId + "/menu"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String itemId = menu.get(0).get("id").asText();

        JsonNode created = objectMapper.readTree(mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + custAToken)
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
        String orderId = created.get("id").asText();

        // Customer B CANNOT read Customer A's order
        mockMvc.perform(get("/api/orders/" + orderId)
                        .header("Authorization", "Bearer " + custBToken))
                .andExpect(status().isForbidden());

        // Customer A CANNOT mark order READY or DELIVERED
        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + custAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READY\"}"))
                .andExpect(status().isForbidden());

        // Restaurant CANNOT mark order PICKED_UP
        Order o = orderRepository.findById(orderId).orElseThrow();
        o.setPaymentStatus(PaymentStatus.SUCCEEDED);
        o.setStatus(OrderStatus.READY);
        o.setReadyAt(Instant.now());
        orderRepository.saveAndFlush(o);

        mockMvc.perform(post("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + restToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PICKED_UP\"}"))
                .andExpect(status().isForbidden());

        // Rider B CANNOT read Rider A's offers
        mockMvc.perform(get("/api/riders/" + riderAId + "/offers")
                        .header("Authorization", "Bearer " + riderBToken))
                .andExpect(status().isForbidden());

        // Rider B CANNOT accept Rider A's offer
        stubNearbyRiders(List.of(riderAId), List.of(2));
        RiderOffer offer = dispatchService.dispatchOrder(orderId).orElseThrow();
        mockMvc.perform(post("/api/riders/" + riderAId + "/offers/" + offer.getId() + "/accept")
                        .header("Authorization", "Bearer " + riderBToken))
                .andExpect(status().isForbidden());

        // Unauthenticated CANNOT access admin overview
        mockMvc.perform(get("/api/admin/overview"))
                .andExpect(status().isUnauthorized());

        // Customer CANNOT access admin overview
        mockMvc.perform(get("/api/admin/overview")
                        .header("Authorization", "Bearer " + custAToken))
                .andExpect(status().isForbidden());
    }

    private void stubNearbyRiders(List<String> riderIds, List<Integer> caps) {
        List<RedisGeoService.NearbyRider> list = new ArrayList<>();
        for (int i = 0; i < riderIds.size(); i++) {
            String rid = riderIds.get(i);
            list.add(new RedisGeoService.NearbyRider(
                    rid,
                    0.3 + (i * 0.1),
                    new RedisGeoService.RiderPresenceSnapshot(rid, 28.614, 77.209, Instant.now(), true, true, caps.get(i), "EVAL_SEED")
            ));
        }
        when(redisGeoService.findNearbyFreshRiders(anyDouble(), anyDouble(), anyDouble(), anyInt()))
                .thenReturn(list);
    }

    private Fixture createActorsAndPlacedOrder() throws Exception {
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riders\":0,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":28.6139,\"lng\":77.2090},\"rider_capacity\":2}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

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

        return new Fixture(List.of(), List.of(), List.of(o.get("id").asText()));
    }

    private Fixture createActorsAndReadyOrders(int orderCount, int riderCount, int riderCapacity) throws Exception {
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "riders": %d,
                                  "restaurants": 1,
                                  "customers": 1,
                                  "near": { "lat": 28.6139, "lng": 77.2090 },
                                  "rider_capacity": %d
                                }
                                """.formatted(riderCount, riderCapacity)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        List<String> riderIds = new ArrayList<>();
        List<Integer> riderCaps = new ArrayList<>();
        for (JsonNode r : eval.get("riders")) {
            riderIds.add(r.get("id").asText());
            riderCaps.add(r.get("capacity").asInt());
        }

        String restId = eval.get("restaurants").get(0).get("id").asText();
        String custToken = eval.get("customers").get(0).get("token").asText();
        JsonNode menu = objectMapper.readTree(mockMvc.perform(get("/api/restaurants/" + restId + "/menu"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String itemId = menu.get(0).get("id").asText();

        List<String> orderIds = new ArrayList<>();
        for (int i = 0; i < orderCount; i++) {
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
            orderIds.add(orderId);
        }
        return new Fixture(riderIds, riderCaps, orderIds);
    }

    private record Fixture(List<String> riderIds, List<Integer> riderCaps, List<String> orderIds) {}
}
