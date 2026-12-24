package com.tomato.live.auth.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.entity.User;
import com.tomato.live.auth.repository.UserRepository;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.BadRequestException;
import com.tomato.live.common.exception.ConflictException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.common.util.GeoUtils;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.customer.entity.Customer;
import com.tomato.live.customer.repository.CustomerRepository;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.restaurant.entity.Restaurant;
import com.tomato.live.restaurant.repository.RestaurantMenuItemRepository;
import com.tomato.live.restaurant.repository.RestaurantRepository;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.entity.RiderAvailability;
import com.tomato.live.rider.repository.RiderRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/profile")
@Tag(name = "Profile", description = "Authenticated profile view & updates for Customer, Rider, Kitchen, and Admin")
public class ProfileController {

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final RiderRepository riderRepository;
    private final RestaurantRepository restaurantRepository;
    private final RestaurantMenuItemRepository menuItemRepository;
    private final OrderRepository orderRepository;
    private final RedisGeoService redisGeoService;

    public ProfileController(UserRepository userRepository,
                             CustomerRepository customerRepository,
                             RiderRepository riderRepository,
                             RestaurantRepository restaurantRepository,
                             RestaurantMenuItemRepository menuItemRepository,
                             OrderRepository orderRepository,
                             RedisGeoService redisGeoService) {
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.riderRepository = riderRepository;
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
        this.orderRepository = orderRepository;
        this.redisGeoService = redisGeoService;
    }

    public record UpdateProfileRequest(
            @Size(max = 120) @JsonProperty("full_name") String fullName,
            @Size(max = 24) String phone,
            @Size(max = 255) @JsonProperty("default_address") String defaultAddress,
            @JsonProperty("default_lat") Double defaultLat,
            @JsonProperty("default_lng") Double defaultLng,
            @Size(max = 160) String name,
            @Size(max = 255) String address,
            @Min(5) @Max(120) @JsonProperty("avg_prep_minutes") Integer avgPrepMinutes,
            @JsonProperty("is_open") Boolean isOpen,
            String availability
    ) {}

    @GetMapping
    @Transactional(readOnly = true)
    @Operation(summary = "Get full real-data profile for the authenticated actor")
    public ResponseEntity<Map<String, Object>> getProfile(@AuthenticationPrincipal UserPrincipal principal) {
        User user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User account not found"));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("user_id", user.getId());
        body.put("actor_id", principal.actorId());
        body.put("email", user.getEmail());
        body.put("phone", user.getPhone());
        body.put("role", user.getRole().name());
        body.put("status", user.getStatus().name());
        body.put("created_at", user.getCreatedAt());

        if (principal.role() == Role.CUSTOMER) {
            Customer c = customerRepository.findById(principal.actorId())
                    .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Customer profile not found"));
            long totalOrders = orderRepository.countByCustomerId(c.getId());
            long delivered = orderRepository.countByCustomerIdAndStatus(c.getId(), OrderStatus.DELIVERED);
            long cancelled = orderRepository.countByCustomerIdAndStatus(c.getId(), OrderStatus.CANCELLED);
            BigDecimal totalSpent = orderRepository.sumDeliveredTotalByCustomerId(c.getId());

            body.put("full_name", c.getFullName());
            body.put("default_address", c.getDefaultAddress());
            body.put("default_lat", c.getDefaultLat());
            body.put("default_lng", c.getDefaultLng());
            body.put("stats", Map.of(
                    "total_orders", totalOrders,
                    "delivered_orders", delivered,
                    "cancelled_orders", cancelled,
                    "total_spent", totalSpent != null ? totalSpent : BigDecimal.ZERO
            ));
        } else if (principal.role() == Role.RIDER) {
            Rider r = riderRepository.findById(principal.actorId())
                    .orElseThrow(() -> new ResourceNotFoundException("RIDER_NOT_FOUND", "Rider profile not found"));
            long totalTrips = orderRepository.countByAssignedRiderId(r.getId());
            long completedTrips = orderRepository.countByAssignedRiderIdAndStatus(r.getId(), OrderStatus.DELIVERED);

            Double liveLat = r.getLastKnownLat() != null ? r.getLastKnownLat().doubleValue() : null;
            Double liveLng = r.getLastKnownLng() != null ? r.getLastKnownLng().doubleValue() : null;
            Instant lastSeen = r.getLastSeenAt();
            boolean online = r.getAvailability() == RiderAvailability.ONLINE;
            try {
                var snap = redisGeoService.getRiderPresence(r.getId());
                if (snap.isPresent()) {
                    liveLat = snap.get().lat();
                    liveLng = snap.get().lng();
                    lastSeen = snap.get().lastSeenAt();
                    online = snap.get().online();
                }
            } catch (RuntimeException ignored) {
                // Fallback to persisted snapshot if Redis is unreachable
            }

            body.put("full_name", r.getFullName());
            body.put("capacity", r.getCapacity());
            body.put("active_deliveries", r.getActiveDeliveries());
            body.put("reserved_offers", r.getReservedOffers());
            body.put("availability", online ? "ONLINE" : "OFFLINE");
            body.put("last_known_lat", liveLat);
            body.put("last_known_lng", liveLng);
            body.put("last_seen_at", lastSeen);
            body.put("stats", Map.of(
                    "total_deliveries", totalTrips,
                    "completed_deliveries", completedTrips,
                    "active_deliveries", r.getActiveDeliveries(),
                    "reserved_offers", r.getReservedOffers()
            ));
        } else if (principal.role() == Role.RESTAURANT) {
            Restaurant rest = restaurantRepository.findById(principal.actorId())
                    .orElseThrow(() -> new ResourceNotFoundException("RESTAURANT_NOT_FOUND", "Kitchen profile not found"));
            long totalOrders = orderRepository.countByRestaurantId(rest.getId());
            long delivered = orderRepository.countByRestaurantIdAndStatus(rest.getId(), OrderStatus.DELIVERED);
            long placed = orderRepository.countByRestaurantIdAndStatus(rest.getId(), OrderStatus.PLACED);
            long accepted = orderRepository.countByRestaurantIdAndStatus(rest.getId(), OrderStatus.ACCEPTED);
            long ready = orderRepository.countByRestaurantIdAndStatus(rest.getId(), OrderStatus.READY);
            BigDecimal revenue = orderRepository.sumDeliveredTotalByRestaurantId(rest.getId());
            long menuCount = menuItemRepository.findByRestaurantIdOrderByCategoryAscNameAsc(rest.getId()).size();

            body.put("name", rest.getName());
            body.put("address", rest.getAddress());
            body.put("lat", rest.getLat());
            body.put("lng", rest.getLng());
            body.put("avg_prep_minutes", rest.getAvgPrepMinutes());
            body.put("is_open", rest.isOpen());
            body.put("stats", Map.of(
                    "total_orders", totalOrders,
                    "active_orders", placed + accepted + ready,
                    "delivered_orders", delivered,
                    "total_revenue", revenue != null ? revenue : BigDecimal.ZERO,
                    "menu_item_count", menuCount
            ));
        } else {
            body.put("full_name", "Platform Administrator");
            body.put("stats", Map.of());
        }

        return ResponseEntity.ok(body);
    }

    @PatchMapping
    @Transactional
    @Operation(summary = "Update editable profile fields for the authenticated actor")
    public ResponseEntity<Map<String, Object>> updateProfile(@AuthenticationPrincipal UserPrincipal principal,
                                                             @Valid @RequestBody UpdateProfileRequest request) {
        User user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User account not found"));

        if (request.phone() != null) {
            String trimmedPhone = request.phone().trim();
            if (trimmedPhone.isEmpty()) {
                user.setPhone(null);
            } else {
                userRepository.findByPhone(trimmedPhone)
                        .filter(existing -> !existing.getId().equals(user.getId()))
                        .ifPresent(existing -> {
                            throw new ConflictException("PHONE_IN_USE", "Phone number is already registered to another account");
                        });
                user.setPhone(trimmedPhone);
            }
            userRepository.save(user);
        }

        if (principal.role() == Role.CUSTOMER) {
            Customer c = customerRepository.findById(principal.actorId())
                    .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Customer profile not found"));
            if (request.fullName() != null && !request.fullName().isBlank()) {
                c.setFullName(request.fullName().trim());
            }
            if (request.defaultAddress() != null) {
                c.setDefaultAddress(request.defaultAddress().trim());
            }
            if (request.defaultLat() != null && request.defaultLng() != null) {
                if (!GeoUtils.isValidCoordinate(request.defaultLat(), request.defaultLng())) {
                    throw new BadRequestException("INVALID_COORDINATES", "Invalid coordinates");
                }
                c.setDefaultLat(BigDecimal.valueOf(request.defaultLat()).setScale(6, RoundingMode.HALF_UP));
                c.setDefaultLng(BigDecimal.valueOf(request.defaultLng()).setScale(6, RoundingMode.HALF_UP));
            }
            customerRepository.save(c);
        } else if (principal.role() == Role.RIDER) {
            Rider r = riderRepository.findById(principal.actorId())
                    .orElseThrow(() -> new ResourceNotFoundException("RIDER_NOT_FOUND", "Rider profile not found"));
            if (request.fullName() != null && !request.fullName().isBlank()) {
                r.setFullName(request.fullName().trim());
            }
            if (request.availability() != null) {
                if ("ONLINE".equalsIgnoreCase(request.availability())) {
                    r.setAvailability(RiderAvailability.ONLINE);
                } else if ("OFFLINE".equalsIgnoreCase(request.availability())) {
                    r.setAvailability(RiderAvailability.OFFLINE);
                    try {
                        redisGeoService.markRiderOffline(r.getId());
                    } catch (RuntimeException ignored) {}
                }
            }
            riderRepository.save(r);
        } else if (principal.role() == Role.RESTAURANT) {
            Restaurant rest = restaurantRepository.findById(principal.actorId())
                    .orElseThrow(() -> new ResourceNotFoundException("RESTAURANT_NOT_FOUND", "Kitchen profile not found"));
            if (request.name() != null && !request.name().isBlank()) {
                rest.setName(request.name().trim());
            }
            if (request.address() != null) {
                rest.setAddress(request.address().trim());
            }
            if (request.avgPrepMinutes() != null) {
                rest.setAvgPrepMinutes(request.avgPrepMinutes());
            }
            if (request.isOpen() != null) {
                rest.setOpen(request.isOpen());
            }
            restaurantRepository.save(rest);
        }

        return getProfile(principal);
    }
}
