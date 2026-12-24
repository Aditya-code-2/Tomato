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
import com.tomato.live.dispatch.service.OfferService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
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
 * Phase 13: High-concurrency dispatch stress test simulating the required
 * 300 orders / 100 riders (capacity 2 = 200 max simultaneous commitments) workload
 * across 16 concurrent dispatch workers.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase13DispatchStressTest {

    private static final Logger log = LoggerFactory.getLogger(Phase13DispatchStressTest.class);

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DispatchService dispatchService;
    @Autowired private OfferService offerService;
    @Autowired private OrderRepository orderRepository;
    @Autowired private RiderRepository riderRepository;
    @Autowired private RiderOfferRepository offerRepository;

    @MockBean private RedisGeoService redisGeoService;
    @MockBean private StringRedisTemplate stringRedisTemplate;
    @MockBean private RedisConnectionFactory redisConnectionFactory;
    @MockBean private RedisMessageListenerContainer redisMessageListenerContainer;

    @Test
    void stressTest300OrdersAcross100RidersWithZeroViolations() throws Exception {
        final int riderCount = 100;
        final int capacityPerRider = 2;
        final int totalOrders = 300;
        final int maxSimultaneous = riderCount * capacityPerRider; // 200

        // 1. Seed 100 riders, 10 restaurants, 20 customers via /api/eval/actors
        JsonNode eval = objectMapper.readTree(mockMvc.perform(post("/api/eval/actors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "riders": %d,
                                  "restaurants": 10,
                                  "customers": 20,
                                  "near": { "lat": 28.6139, "lng": 77.2090 },
                                  "rider_capacity": %d
                                }
                                """.formatted(riderCount, capacityPerRider)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        List<String> riderIds = new ArrayList<>(riderCount);
        for (JsonNode r : eval.get("riders")) {
            riderIds.add(r.get("id").asText());
        }

        List<String> restIds = new ArrayList<>();
        List<String> menuIds = new ArrayList<>();
        for (JsonNode rest : eval.get("restaurants")) {
            String rid = rest.get("id").asText();
            restIds.add(rid);
            JsonNode menu = objectMapper.readTree(mockMvc.perform(get("/api/restaurants/" + rid + "/menu"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString());
            menuIds.add(menu.get(0).get("id").asText());
        }
        String custToken = eval.get("customers").get(0).get("token").asText();

        // 2. Stub Redis GEO returning a shuffled slice of fresh online riders (simulating realistic nearby sets)
        when(redisGeoService.findNearbyFreshRiders(anyDouble(), anyDouble(), anyDouble(), anyInt()))
                .thenAnswer(inv -> {
                    int limit = Math.min(inv.getArgument(3), riderIds.size());
                    List<String> copy = new ArrayList<>(riderIds);
                    Collections.shuffle(copy);
                    List<RedisGeoService.NearbyRider> out = new ArrayList<>(limit);
                    Instant now = Instant.now();
                    for (int i = 0; i < limit; i++) {
                        String id = copy.get(i);
                        out.add(new RedisGeoService.NearbyRider(
                                id,
                                0.2 + (i * 0.12),
                                new RedisGeoService.RiderPresenceSnapshot(id, 28.614, 77.209, now, true, true, capacityPerRider, "EVAL_SEED")
                        ));
                    }
                    return out;
                });

        // 3. Create 300 READY orders
        List<String> orderIds = new ArrayList<>(totalOrders);
        for (int i = 0; i < totalOrders; i++) {
            String restId = restIds.get(i % restIds.size());
            String itemId = menuIds.get(i % menuIds.size());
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
            orderIds.add(o.get("id").asText());
        }

        // Batch mark orders READY + payment SUCCEEDED
        Instant readyAt = Instant.now();
        List<Order> entities = orderRepository.findAllById(orderIds);
        for (Order entity : entities) {
            entity.setPaymentStatus(PaymentStatus.SUCCEEDED);
            entity.setStatus(OrderStatus.READY);
            entity.setReadyAt(readyAt);
        }
        orderRepository.saveAllAndFlush(entities);

        // 4. Fire all 300 orders concurrently into 16 dispatch workers
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        ConcurrentLinkedQueue<Long> latenciesMs = new ConcurrentLinkedQueue<>();
        ConcurrentLinkedQueue<RiderOffer> createdOffers = new ConcurrentLinkedQueue<>();
        AtomicInteger transientLocks = new AtomicInteger();

        long waveStartNs = System.nanoTime();
        List<Future<?>> futures = new ArrayList<>(totalOrders);
        for (String orderId : orderIds) {
            futures.add(pool.submit(() -> {
                start.await();
                long t0 = System.nanoTime();
                try {
                    Optional<RiderOffer> offer = dispatchService.dispatchOrder(orderId);
                    offer.ifPresent(createdOffers::add);
                } catch (PessimisticLockingFailureException ex) {
                    transientLocks.incrementAndGet();
                } finally {
                    latenciesMs.add((System.nanoTime() - t0) / 1_000_000L);
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> ft : futures) {
            ft.get(60, TimeUnit.SECONDS);
        }
        pool.shutdownNow();
        long waveElapsedMs = (System.nanoTime() - waveStartNs) / 1_000_000L;

        // 5. Hard invariant verification across ALL 100 riders and ALL 300 orders
        List<Rider> riders = riderRepository.findAllById(riderIds);
        int totalReserved = 0;
        int totalActive = 0;
        for (Rider r : riders) {
            assertThat(r.getReservedOffers()).isGreaterThanOrEqualTo(0);
            assertThat(r.getActiveDeliveries()).isGreaterThanOrEqualTo(0);
            assertThat(r.getActiveDeliveries() + r.getReservedOffers())
                    .as("Rider %s must never exceed capacity %d", r.getId(), capacityPerRider)
                    .isLessThanOrEqualTo(capacityPerRider);
            totalReserved += r.getReservedOffers();
            totalActive += r.getActiveDeliveries();
        }

        int pendingOrderCount = 0;
        for (String orderId : orderIds) {
            List<RiderOffer> pending = offerRepository.findByOrderIdAndStatus(orderId, OfferStatus.PENDING);
            assertThat(pending.size())
                    .as("Order %s must have at most 1 PENDING offer", orderId)
                    .isLessThanOrEqualTo(1);
            pendingOrderCount += pending.size();
        }

        // Exact conservation law
        assertThat(pendingOrderCount).isEqualTo(createdOffers.size());
        assertThat(totalReserved).isEqualTo(pendingOrderCount);
        assertThat(totalReserved).isLessThanOrEqualTo(maxSimultaneous);
        assertThat(totalActive).isEqualTo(0);

        List<Long> sortedLat = new ArrayList<>(latenciesMs);
        Collections.sort(sortedLat);
        long p50 = percentile(sortedLat, 50);
        long p95 = percentile(sortedLat, 95);
        long p99 = percentile(sortedLat, 99);
        double throughput = totalOrders / Math.max(0.001, waveElapsedMs / 1000.0);

        log.info("PHASE 13 STRESS WAVE 1: orders={} riders={} cap={} elapsed={}ms throughput={}/s offersCreated={} waiting={} transientLocks={} p50={}ms p95={}ms p99={}ms",
                totalOrders, riderCount, capacityPerRider, waveElapsedMs,
                String.format("%.1f", throughput), createdOffers.size(),
                totalOrders - createdOffers.size(), transientLocks.get(), p50, p95, p99);

        // 6. Verify atomic acceptance of every issued offer preserves conservation
        AtomicInteger acceptedCount = new AtomicInteger();
        for (RiderOffer offer : createdOffers) {
            String rid = offer.getRider().getId();
            UserPrincipal principal = new UserPrincipal("stress-u-" + rid, rid, "s@test.com", Role.RIDER);
            offerService.acceptOffer(principal, rid, offer.getId());
            acceptedCount.incrementAndGet();
        }

        List<Rider> afterAccept = riderRepository.findAllById(riderIds);
        int activeAfterAccept = 0;
        for (Rider r : afterAccept) {
            assertThat(r.getReservedOffers()).isEqualTo(0);
            assertThat(r.getActiveDeliveries()).isLessThanOrEqualTo(capacityPerRider);
            activeAfterAccept += r.getActiveDeliveries();
        }
        assertThat(activeAfterAccept).isEqualTo(acceptedCount.get());
        log.info("PHASE 13 STRESS ACCEPT PASS: accepted={} activeCommitments={} violations=0",
                acceptedCount.get(), activeAfterAccept);
    }

    private long percentile(List<Long> sorted, int pct) {
        if (sorted.isEmpty()) return 0;
        int idx = Math.min(sorted.size() - 1, Math.max(0, (int) Math.ceil((pct / 100.0) * sorted.size()) - 1));
        return sorted.get(idx);
    }
}
