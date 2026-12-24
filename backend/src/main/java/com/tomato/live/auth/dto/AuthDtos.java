package com.tomato.live.auth.dto;

import com.tomato.live.auth.entity.Role;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public final class AuthDtos {

    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 160) String email,
            @Size(max = 24) String phone,
            @NotBlank @Size(min = 8, max = 128) String password,
            @NotBlank @Size(max = 120) String fullName,
            @NotNull Role role,
            // Optional restaurant fields (required when role == RESTAURANT)
            @Size(max = 160) String restaurantName,
            @DecimalMin("-90.0") @DecimalMax("90.0") BigDecimal lat,
            @DecimalMin("-180.0") @DecimalMax("180.0") BigDecimal lng,
            @Size(max = 255) String address,
            // Optional rider capacity (used when role == RIDER)
            @Min(1) @Max(10) Integer capacity
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password,
            // Optional portal role lock: when supplied, backend rejects cross-portal logins with 403
            Role expectedRole
    ) {}

    public record RefreshRequest(
            @NotBlank String refreshToken
    ) {}

    public record LogoutRequest(
            String refreshToken
    ) {}

    public record AuthResponse(
            String accessToken,
            String refreshToken,
            String tokenType,
            long expiresInSeconds,
            UserSummary user
    ) {}

    public record UserSummary(
            String userId,
            String actorId,
            String email,
            Role role
    ) {}
}
