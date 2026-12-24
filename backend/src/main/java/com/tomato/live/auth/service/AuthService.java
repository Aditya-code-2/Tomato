package com.tomato.live.auth.service;

import com.tomato.live.auth.dto.AuthDtos;
import com.tomato.live.auth.entity.RefreshToken;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.entity.User;
import com.tomato.live.auth.entity.UserStatus;
import com.tomato.live.auth.repository.RefreshTokenRepository;
import com.tomato.live.auth.repository.UserRepository;
import com.tomato.live.auth.security.JwtService;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.exception.BadRequestException;
import com.tomato.live.common.exception.ConflictException;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.common.exception.UnauthorizedException;
import com.tomato.live.common.util.IdGenerator;
import com.tomato.live.customer.entity.Customer;
import com.tomato.live.customer.repository.CustomerRepository;
import com.tomato.live.restaurant.entity.Restaurant;
import com.tomato.live.restaurant.repository.RestaurantRepository;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final RestaurantRepository restaurantRepository;
    private final RiderRepository riderRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenHashingService tokenHashingService;
    private final TomatoProperties properties;
    private final Clock clock;

    public AuthService(UserRepository userRepository,
                       CustomerRepository customerRepository,
                       RestaurantRepository restaurantRepository,
                       RiderRepository riderRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       TokenHashingService tokenHashingService,
                       TomatoProperties properties,
                       Clock clock) {
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tokenHashingService = tokenHashingService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest request) {
        if (request.role() == Role.ADMIN) {
            throw new ForbiddenException("ADMIN_SIGNUP_DISABLED", "ADMIN accounts cannot be self-registered");
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("EMAIL_EXISTS", "An account with this email already exists");
        }
        String phone = (request.phone() != null && !request.phone().isBlank()) ? request.phone().trim() : null;
        if (phone != null && userRepository.existsByPhone(phone)) {
            throw new ConflictException("PHONE_EXISTS", "An account with this phone number already exists");
        }

        User user = new User(
                IdGenerator.nextId(),
                normalizedEmail,
                phone,
                passwordEncoder.encode(request.password()),
                request.role()
        );
        userRepository.save(user);

        String actorId = createProfileForRole(user, request);
        return issueTokenPair(user, actorId, IdGenerator.nextId());
    }

    @Transactional
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password"));

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenException("ACCOUNT_SUSPENDED", "Account is suspended");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password");
        }

        // Strict cross-portal isolation: prevent using credentials from one role on another role's portal.
        if (request.expectedRole() != null && user.getRole() != request.expectedRole()) {
            log.warn("Blocked cross-portal login attempt for email={} actualRole={} expectedRole={}",
                    normalizedEmail, user.getRole(), request.expectedRole());
            throw new ForbiddenException(
                    "PORTAL_ROLE_MISMATCH",
                    "This account is registered as " + user.getRole()
                            + " and cannot sign in to the " + request.expectedRole() + " portal."
            );
        }

        String actorId = resolveActorId(user);
        return issueTokenPair(user, actorId, IdGenerator.nextId());
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthDtos.AuthResponse refresh(AuthDtos.RefreshRequest request) {
        Instant now = clock.instant();
        String hash = tokenHashingService.sha256Hex(request.refreshToken());
        RefreshToken existing = refreshTokenRepository.findByTokenHashWithUser(hash)
                .orElseThrow(() -> new UnauthorizedException("INVALID_REFRESH_TOKEN", "Invalid refresh token"));

        if (existing.isRevoked()) {
            // Reuse detection: revoke entire token family to contain stolen refresh tokens
            int revoked = refreshTokenRepository.revokeFamily(existing.getFamilyId(), now);
            log.warn("Refresh token reuse detected for user {}, revoked {} tokens in family {}",
                    existing.getUser().getId(), revoked, existing.getFamilyId());
            throw new UnauthorizedException("REFRESH_TOKEN_REUSED", "Refresh token was already revoked. Please sign in again.");
        }
        if (existing.isExpired(now)) {
            existing.setRevokedAt(now);
            throw new UnauthorizedException("REFRESH_TOKEN_EXPIRED", "Refresh token has expired");
        }

        User user = existing.getUser();
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenException("ACCOUNT_SUSPENDED", "Account is suspended");
        }

        // Rotate refresh token
        existing.setRevokedAt(now);
        String actorId = resolveActorId(user);
        return issueTokenPair(user, actorId, existing.getFamilyId());
    }

    @Transactional
    public void logout(UserPrincipal principal, AuthDtos.LogoutRequest request) {
        Instant now = clock.instant();
        if (request != null && request.refreshToken() != null && !request.refreshToken().isBlank()) {
            String hash = tokenHashingService.sha256Hex(request.refreshToken());
            refreshTokenRepository.findByTokenHashWithUser(hash).ifPresent(token -> {
                if (token.getUser().getId().equals(principal.userId())) {
                    refreshTokenRepository.revokeFamily(token.getFamilyId(), now);
                }
            });
        } else {
            refreshTokenRepository.revokeAllForUser(principal.userId(), now);
        }
    }

    private String createProfileForRole(User user, AuthDtos.RegisterRequest req) {
        return switch (user.getRole()) {
            case CUSTOMER -> {
                Customer customer = new Customer(
                        IdGenerator.nextId(),
                        user,
                        req.fullName().trim(),
                        req.address(),
                        req.lat(),
                        req.lng()
                );
                yield customerRepository.save(customer).getId();
            }
            case RESTAURANT -> {
                if (req.lat() == null || req.lng() == null) {
                    throw new BadRequestException("RESTAURANT_LOCATION_REQUIRED",
                            "Restaurant registration requires lat and lng coordinates");
                }
                String restName = (req.restaurantName() != null && !req.restaurantName().isBlank())
                        ? req.restaurantName().trim()
                        : req.fullName().trim();
                Restaurant restaurant = new Restaurant(
                        IdGenerator.nextId(),
                        user,
                        restName,
                        req.lat(),
                        req.lng(),
                        15,
                        req.address()
                );
                yield restaurantRepository.save(restaurant).getId();
            }
            case RIDER -> {
                int capacity = req.capacity() != null ? req.capacity() : properties.rider().defaultCapacity();
                // Production riders ALWAYS start OFFLINE until their first valid GPS location ping
                Rider rider = Rider.createOffline(IdGenerator.nextId(), user, req.fullName().trim(), capacity);
                yield riderRepository.save(rider).getId();
            }
            case ADMIN -> user.getId();
        };
    }

    private String resolveActorId(User user) {
        return switch (user.getRole()) {
            case CUSTOMER -> customerRepository.findByUserId(user.getId())
                    .map(Customer::getId)
                    .orElseThrow(() -> new IllegalStateException("Customer profile missing for user " + user.getId()));
            case RESTAURANT -> restaurantRepository.findFirstByUserId(user.getId())
                    .map(Restaurant::getId)
                    .orElseThrow(() -> new IllegalStateException("Restaurant profile missing for user " + user.getId()));
            case RIDER -> riderRepository.findByUserId(user.getId())
                    .map(Rider::getId)
                    .orElseThrow(() -> new IllegalStateException("Rider profile missing for user " + user.getId()));
            case ADMIN -> user.getId();
        };
    }

    private AuthDtos.AuthResponse issueTokenPair(User user, String actorId, String familyId) {
        Instant now = clock.instant();
        String accessToken = jwtService.issueAccessToken(user.getId(), actorId, user.getEmail(), user.getRole());

        String rawRefresh = tokenHashingService.generateOpaqueToken();
        String refreshHash = tokenHashingService.sha256Hex(rawRefresh);
        Instant refreshExp = now.plus(properties.jwt().refreshTokenTtlDays(), ChronoUnit.DAYS);

        RefreshToken stored = new RefreshToken(IdGenerator.nextId(), user, refreshHash, familyId, refreshExp, now);
        refreshTokenRepository.save(stored);

        return new AuthDtos.AuthResponse(
                accessToken,
                rawRefresh,
                "Bearer",
                jwtService.getAccessTokenTtlSeconds(),
                new AuthDtos.UserSummary(user.getId(), actorId, user.getEmail(), user.getRole())
        );
    }
}
