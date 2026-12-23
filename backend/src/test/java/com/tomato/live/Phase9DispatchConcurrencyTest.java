package com.tomato.live;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.ConflictException;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.dispatch.entity.OfferStatus;
import com.tomato.live.dispatch.entity.RiderOffer;
import com.tomato.live.dispatch.repository.RiderAssignmentRepository;
import com.tomato.live.dispatch.repository.RiderOfferRepository;
import com.tomato.live.dispatch.service.DispatchService;
import com.tomato.live.dispatch.service.OfferService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase9DispatchConcurrencyTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DispatchService dispatchService;
    @Autowired private OfferService offerService;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RiderRepository riderRepository;
    @Autowired private RiderOfferRepository offerRepository;
    @Autowired private RiderAssignmentRepository assignmentRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void fullOfferAcceptPickupDeliverAndExactOffersApiContract() throws Exception {
        Fixture f = createReadyOrders(1, 1, 2);
        stubNearbyRiders(f.riderIds, f.riderCapacities);

        Optional<RiderOffer> created = dispatchService.dispatchOrder(f.orderIds.get(0));
        assertThat(created).isPresent();
        String offerId = created.get().getId();
        String riderId = f.riderIds.get(0);
        String riderToken = f.riderTokens.get(0);

        // Reservation incremented safely
        Rider afterOffer = riderRepository.findById(riderId).orElseThrow();
        assertThat(afterOffer.getReservedOffers()).isEqualTo(1);
        assertThat(afterOffer.getActiveDeliveries()).isEqualTo(0);

        // Exact contract: GET /api/riders/:id/offers -> { offers: [{ offer_id, order_id }] }
        mockMvc.perform(get("/api/riders/" + riderId + "/offers")
                        .header("Authorization", "Bearer " + riderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offers.length()").value(1))
                .andExpect(jsonPath("$.offers[0].offer_id").value(offerId))
                .andExpect(jsonPath("$.offers[0].order_id").value(f.orderIds.get(0)));

        // Accept offer atomically
        mockMvc.perform(post("/api/riders/" + riderId + "/offers/" + offerId + "/accept")
                        .header("Authorization", "Bearer " + riderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.order_id").value(f.orderIds.get(0)))
                .andExpect(jsonPath("$.rider_id").value(riderId));

        Rider afterAccept = riderRepository.findById(riderId).orElseThrow();
        assertThat(afterAccept.getReservedOffers()).isEqualTo(0);
        assertThat(afterAccept.getActiveDeliveries()).isEqualTo(1);

        // Rider picks up -> delivers -> capacity released
        mockMvc.perform(post("/api/orders/" + f.orderIds.get(0) + "/status")
                        .header("Authorization", "Bearer " + riderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PICKED_UP\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKED_UP"));

        mockMvc.perform(post("/api/orders/" + f.orderIds.get(0) + "/status")
                        .header("Authorization", "Bearer " + riderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));

        Rider afterDeliver = riderRepository.findById(riderId).orElseThrow();
        assertThat(afterDeliver.getActiveDeliveries()).isEqualTo(0);
        assertThat(afterDeliver.getReservedOffers()).isEqualTo(0);
    }

    @Test
    void concurrentAcceptRaceAllowsExactlyOneWinner() throws Exception {
        Fixture f = createReadyOrders(1, 1, 2);
        stubNearbyRiders(f.riderIds, f.riderCapacities);

        RiderOffer offer = dispatchService.dispatchOrder(f.orderIds.get(0)).orElseThrow();
        UserPrincipal principal = new UserPrincipal("u-race", f.riderIds.get(0), "race@test.com", Role.RIDER);

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    offerService.acceptOffer(principal, f.riderIds.get(0), offer.getId());
                    wins.incrementAndGet();
                } catch (ConflictException ex) {
                    conflicts.incrementAndGet();
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> ft : futures) {
            ft.get();
        }
        pool.shutdown();

        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(threads - 1);
        assertThat(assignmentRepository.findActiveByOrderId(f.orderIds.get(0))).isPresent();
        Rider rider = riderRepository.findById(f.riderIds.get(0)).orElseThrow();
        assertThat(rider.getActiveDeliveries()).isEqualTo(1);
        assertThat(rider.getReservedOffers()).isEqualTo(0);
    }

    @Test
    void concurrentDispatchWorkersCreateAtMostOnePendingOffer() throws Exception {
        Fixture f = createReadyOrders(1, 3, 2);
        stubNearbyRiders(f.riderIds, f.riderCapacities);

        int workers = 6;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Optional<RiderOffer>>> tasks = new ArrayList<>();
        for (int i = 0; i < workers; i++) {
            tasks.add(() -> {
                start.await();
                return dispatchService.dispatchOrder(f.orderIds.get(0));
            });
        }
        List<Future<Optional<RiderOffer>>> futures = new ArrayList<>();
        for (Callable<Optional<RiderOffer>> task : tasks) {
            futures.add(pool.submit(task));
        }
        start.countDown();

        int createdCount = 0;
        for (Future<Optional<RiderOffer>> ft : futures) {
            if (ft.get().isPresent()) {
                createdCount++;
            }
        }
        pool.shutdown();

        assertThat(createdCount).isEqualTo(1);
        assertThat(offerRepository.findByOrderIdAndStatus(f.orderIds.get(0), OfferStatus.PENDING)).hasSize(1);
    }

    @Test
    void riderCapacityTwoNeverExceededAcrossFiveConcurrentOrders() throws Exception {
        Fixture f = createReadyOrders(5, 1, 2);
        stubNearbyRiders(f.riderIds, f.riderCapacities);

        int createdOffers = 0;
        for (String orderId : f.orderIds) {
            if (dispatchService.dispatchOrder(orderId).isPresent()) {
                createdOffers++;
            }
        }

        Rider rider = riderRepository.findById(f.riderIds.get(0)).orElseThrow();
        assertThat(createdOffers).isEqualTo(2);
        assertThat(rider.getReservedOffers() + rider.getActiveDeliveries()).isLessThanOrEqualTo(2);
    }

    @Test
    void expiredOfferCannotBeAcceptedAndReoffersNextRider() throws Exception {
        Fixture f = createReadyOrders(1, 2, 2);
        stubNearbyRiders(f.riderIds, f.riderCapacities);

        RiderOffer firstOffer = dispatchService.dispatchOrder(f.orderIds.get(0)).orElseThrow();
        String firstRiderId = firstOffer.getRider().getId();
        String firstRiderToken = f.riderTokens.get(f.riderIds.indexOf(firstRiderId));

        // Force expiration past due in DB
        jdbcTemplate.update("UPDATE rider_offers SET expires_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(5)), firstOffer.getId());

        // Late accept MUST be rejected with 409
        mockMvc.perform(post("/api/riders/" + firstRiderId + "/offers/" + firstOffer.getId() + "/accept")
                        .header("Authorization", "Bearer " + firstRiderToken))
                .andExpect(status().isConflict());

        // Expiry releases reservation atomically
        assertThat(offerService.expireOffer(firstOffer.getId())).isTrue();
        assertThat(offerService.expireOffer(firstOffer.getId())).isFalse(); // idempotent

        Rider firstAfter = riderRepository.findById(firstRiderId).orElseThrow();
        assertThat(firstAfter.getReservedOffers()).isEqualTo(0);

        // Next dispatch picks the SECOND rider (excludes expired first rider)
        RiderOffer secondOffer = dispatchService.dispatchOrder(f.orderIds.get(0)).orElseThrow();
        assertThat(secondOffer.getRider().getId()).isNotEqualTo(firstRiderId);
    }

    private void stubNearbyRiders(List<String> riderIds, List<Integer> caps) {
        List<RedisGeoService.NearbyRider> list = new ArrayList<>();
        for (int i = 0; i < riderIds.size(); i++) {
            String rid = riderIds.get(i);
            list.add(new RedisGeoService.NearbyRider(
                    rid,
                    0.3 + (i * 0.2),
                    new RedisGeoService.RiderPresenceSnapshot(rid, 28.614, 77.209, Instant.now(), true, true, caps.get(i), "EVAL_SEED")
            ));
        }
        when(redisGeoService.findNearbyFreshRiders(anyDouble(), anyDouble(), anyDouble(), anyInt()))
                .thenReturn(list);
    }

    private Fixture createReadyOrders(int orderCount, int riderCount, int riderCapacity) throws Exception {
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
        List<String> riderTokens = new ArrayList<>();
        List<Integer> riderCaps = new ArrayList<>();
        for (JsonNode r : eval.get("riders")) {
            riderIds.add(r.get("id").asText());
            riderTokens.add(r.get("token").asText());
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
        return new Fixture(riderIds, riderTokens, riderCaps, orderIds);
    }

    private record Fixture(List<String> riderIds, List<String> riderTokens, List<Integer> riderCapacities, List<String> orderIds) {}
}
