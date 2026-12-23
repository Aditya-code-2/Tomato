package com.tomato.live.eval.service;

import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.entity.User;
import com.tomato.live.auth.repository.UserRepository;
import com.tomato.live.auth.security.JwtService;
import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.exception.BadRequestException;
import com.tomato.live.common.util.GeoUtils;
import com.tomato.live.common.util.IdGenerator;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.customer.entity.Customer;
import com.tomato.live.customer.repository.CustomerRepository;
import com.tomato.live.eval.dto.EvalDtos;
import com.tomato.live.restaurant.entity.Restaurant;
import com.tomato.live.restaurant.entity.RestaurantMenuItem;
import com.tomato.live.restaurant.repository.RestaurantMenuItemRepository;
import com.tomato.live.restaurant.repository.RestaurantRepository;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Isolated service for automated evaluation actor generation.
 * Only loaded when tomato.eval.enabled=true.
 *
 * Evaluation riders are explicitly initialized ONLINE with randomized coordinates
 * near request.near.{lat,lng} and immediately indexed in Redis GEO while still
 * honoring the standard 60-second stale-location/offline cutoff.
 */
@Service
@ConditionalOnProperty(prefix = "tomato.eval", name = "enabled", havingValue = "true")
public class EvalActorService {

    private static final Logger log = LoggerFactory.getLogger(EvalActorService.class);
    private static final String SOURCE_EVAL_SEED = "EVAL_SEED";

    private final UserRepository userRepository;
    private final RiderRepository riderRepository;
    private final RestaurantRepository restaurantRepository;
    private final RestaurantMenuItemRepository menuItemRepository;
    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RedisGeoService redisGeoService;
    private final TomatoProperties properties;
    private final Clock clock;

    public EvalActorService(UserRepository userRepository,
                            RiderRepository riderRepository,
                            RestaurantRepository restaurantRepository,
                            RestaurantMenuItemRepository menuItemRepository,
                            CustomerRepository customerRepository,
                            PasswordEncoder passwordEncoder,
                            JwtService jwtService,
                            RedisGeoService redisGeoService,
                            TomatoProperties properties,
                            Clock clock) {
        this.userRepository = userRepository;
        this.riderRepository = riderRepository;
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
        this.customerRepository = customerRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.redisGeoService = redisGeoService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public EvalDtos.EvalActorsResponse createActors(EvalDtos.EvalActorsRequest request) {
        int totalRequested = request.riders() + request.restaurants() + request.customers();
        if (totalRequested > properties.eval().maxActorsPerCall()) {
            throw new BadRequestException("EVAL_LIMIT_EXCEEDED",
                    "Requested actors exceed limit of " + properties.eval().maxActorsPerCall());
        }

        double baseLat = request.near().lat();
        double baseLng = request.near().lng();
        if (!GeoUtils.isValidCoordinate(baseLat, baseLng)) {
            throw new BadRequestException("INVALID_COORDINATES", "Invalid near.lat / near.lng coordinates");
        }

        int riderCapacity = request.riderCapacity() != null
                ? request.riderCapacity()
                : properties.rider().defaultCapacity();
        String batchTag = UUID.randomUUID().toString().substring(0, 8);
        // Hash one random password per batch instead of 160 BCrypt rounds for fast seeding
        String sharedBatchHash = passwordEncoder.encode("eval-" + UUID.randomUUID());
        Instant now = clock.instant();

        List<EvalDtos.EvalRider> riders = seedRiders(request.riders(), riderCapacity, baseLat, baseLng, batchTag, sharedBatchHash, now);
        List<EvalDtos.EvalActor> restaurants = seedRestaurants(request.restaurants(), baseLat, baseLng, batchTag, sharedBatchHash);
        List<EvalDtos.EvalActor> customers = seedCustomers(request.customers(), baseLat, baseLng, batchTag, sharedBatchHash);

        log.info("Eval batch {} created: {} riders (cap={}, GEO seeded), {} restaurants, {} customers near ({}, {})",
                batchTag, riders.size(), riderCapacity, restaurants.size(), customers.size(), baseLat, baseLng);

        return new EvalDtos.EvalActorsResponse(riders, restaurants, customers);
    }

    private List<EvalDtos.EvalRider> seedRiders(int count,
                                                int capacity,
                                                double baseLat,
                                                double baseLng,
                                                String batchTag,
                                                String passwordHash,
                                                Instant now) {
        List<EvalDtos.EvalRider> result = new ArrayList<>(count);
        List<User> usersToSave = new ArrayList<>(count);
        List<Rider> ridersToSave = new ArrayList<>(count);
        List<GeoUtils.LatLng> coords = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            String userId = IdGenerator.nextId();
            String riderId = IdGenerator.nextId();
            String email = "eval-rider-" + batchTag + "-" + i + "@eval.tomato.local";
            GeoUtils.LatLng point = GeoUtils.randomOffsetNear(
                    baseLat,
                    baseLng,
                    properties.eval().jitterMinMeters(),
                    properties.eval().jitterMaxMeters()
            );

            User user = new User(userId, email, null, passwordHash, Role.RIDER);
            Rider rider = Rider.createSeededForEval(
                    riderId,
                    user,
                    "Eval Rider " + i,
                    capacity,
                    BigDecimal.valueOf(point.lat()),
                    BigDecimal.valueOf(point.lng()),
                    now
            );

            usersToSave.add(user);
            ridersToSave.add(rider);
            coords.add(point);
        }

        userRepository.saveAll(usersToSave);
        riderRepository.saveAll(ridersToSave);

        for (int i = 0; i < count; i++) {
            Rider rider = ridersToSave.get(i);
            GeoUtils.LatLng point = coords.get(i);
            // Immediately seed Redis GEO + presence hash with current timestamp (60s stale rule still applies)
            redisGeoService.updateRiderLocation(rider.getId(), point.lat(), point.lng(), capacity, now, SOURCE_EVAL_SEED);

            String token = jwtService.issueAccessToken(
                    rider.getUser().getId(),
                    rider.getId(),
                    rider.getUser().getEmail(),
                    Role.RIDER
            );
            result.add(new EvalDtos.EvalRider(rider.getId(), token, capacity));
        }

        return result;
    }

    private List<EvalDtos.EvalActor> seedRestaurants(int count,
                                                     double baseLat,
                                                     double baseLng,
                                                     String batchTag,
                                                     String passwordHash) {
        List<EvalDtos.EvalActor> result = new ArrayList<>(count);
        List<User> usersToSave = new ArrayList<>(count);
        List<Restaurant> restaurantsToSave = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            String userId = IdGenerator.nextId();
            String restId = IdGenerator.nextId();
            String email = "eval-restaurant-" + batchTag + "-" + i + "@eval.tomato.local";
            GeoUtils.LatLng point = GeoUtils.randomOffsetNear(baseLat, baseLng, 50.0, 900.0);

            User user = new User(userId, email, null, passwordHash, Role.RESTAURANT);
            Restaurant restaurant = new Restaurant(
                    restId,
                    user,
                    "Eval Restaurant " + i,
                    BigDecimal.valueOf(point.lat()),
                    BigDecimal.valueOf(point.lng()),
                    12,
                    "Eval Kitchen Zone " + i
            );
            usersToSave.add(user);
            restaurantsToSave.add(restaurant);
        }

        userRepository.saveAll(usersToSave);
        restaurantRepository.saveAll(restaurantsToSave);

        List<RestaurantMenuItem> menuItemsToSave = new ArrayList<>(restaurantsToSave.size() * 2);
        for (Restaurant rest : restaurantsToSave) {
            menuItemsToSave.add(new RestaurantMenuItem(
                    IdGenerator.nextId(), rest, "Signature Biryani", "Eval default main",
                    new BigDecimal("250.00"), true, "Mains", null));
            menuItemsToSave.add(new RestaurantMenuItem(
                    IdGenerator.nextId(), rest, "Paneer Tikka Roll", "Eval default snack",
                    new BigDecimal("150.00"), true, "Starters", null));
        }
        menuItemRepository.saveAll(menuItemsToSave);

        for (Restaurant rest : restaurantsToSave) {
            String token = jwtService.issueAccessToken(
                    rest.getUser().getId(),
                    rest.getId(),
                    rest.getUser().getEmail(),
                    Role.RESTAURANT
            );
            result.add(new EvalDtos.EvalActor(rest.getId(), token));
        }
        return result;
    }

    private List<EvalDtos.EvalActor> seedCustomers(int count,
                                                   double baseLat,
                                                   double baseLng,
                                                   String batchTag,
                                                   String passwordHash) {
        List<EvalDtos.EvalActor> result = new ArrayList<>(count);
        List<User> usersToSave = new ArrayList<>(count);
        List<Customer> customersToSave = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            String userId = IdGenerator.nextId();
            String customerId = IdGenerator.nextId();
            String email = "eval-customer-" + batchTag + "-" + i + "@eval.tomato.local";
            GeoUtils.LatLng point = GeoUtils.randomOffsetNear(baseLat, baseLng, 100.0, 1500.0);

            User user = new User(userId, email, null, passwordHash, Role.CUSTOMER);
            Customer customer = new Customer(
                    customerId,
                    user,
                    "Eval Customer " + i,
                    "Eval Delivery Point " + i,
                    BigDecimal.valueOf(point.lat()),
                    BigDecimal.valueOf(point.lng())
            );
            usersToSave.add(user);
            customersToSave.add(customer);
        }

        userRepository.saveAll(usersToSave);
        customerRepository.saveAll(customersToSave);

        for (Customer customer : customersToSave) {
            String token = jwtService.issueAccessToken(
                    customer.getUser().getId(),
                    customer.getId(),
                    customer.getUser().getEmail(),
                    Role.CUSTOMER
            );
            result.add(new EvalDtos.EvalActor(customer.getId(), token));
        }
        return result;
    }
}
