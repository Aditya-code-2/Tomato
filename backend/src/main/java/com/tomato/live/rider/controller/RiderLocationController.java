package com.tomato.live.rider.controller;

import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.rider.dto.RiderLocationDtos;
import com.tomato.live.rider.service.RiderLocationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/riders")
@Tag(name = "Riders & Geolocation", description = "High-frequency Redis GEO GPS updates and rider presence")
public class RiderLocationController {

    private final RiderLocationService locationService;

    public RiderLocationController(RiderLocationService locationService) {
        this.locationService = locationService;
    }

    @PostMapping("/{id}/location")
    @PreAuthorize("hasAnyRole('RIDER', 'ADMIN')")
    @Operation(summary = "Update rider GPS location in Redis GEO (zero MySQL writes)")
    public ResponseEntity<RiderLocationDtos.LocationUpdateResponse> updateLocation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @Valid @RequestBody RiderLocationDtos.LocationUpdateRequest request) {
        return ResponseEntity.ok(locationService.updateLocation(principal, id, request));
    }

    @GetMapping("/{id}/location")
    @PreAuthorize("hasAnyRole('RIDER', 'ADMIN')")
    @Operation(summary = "Fetch current rider hot location and online freshness from Redis")
    public ResponseEntity<RiderLocationDtos.RiderPresenceResponse> getLocation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id) {
        return ResponseEntity.ok(locationService.getPresence(principal, id));
    }

    @PostMapping("/{id}/availability")
    @PreAuthorize("hasAnyRole('RIDER', 'ADMIN')")
    @Operation(summary = "Toggle rider ONLINE/OFFLINE availability")
    public ResponseEntity<RiderLocationDtos.RiderPresenceResponse> setAvailability(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @Valid @RequestBody RiderLocationDtos.AvailabilityRequest request) {
        return ResponseEntity.ok(locationService.setAvailability(principal, id, request.online()));
    }

    @GetMapping("/nearby")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Find nearby fresh online riders using Redis GEO radius search")
    public ResponseEntity<List<RiderLocationDtos.NearbyRiderResponse>> findNearby(
            @RequestParam double lat,
            @RequestParam double lng,
            @RequestParam(defaultValue = "3.0") double radiusKm,
            @RequestParam(defaultValue = "25") int limit) {
        return ResponseEntity.ok(locationService.findNearby(lat, lng, radiusKm, limit));
    }
}
