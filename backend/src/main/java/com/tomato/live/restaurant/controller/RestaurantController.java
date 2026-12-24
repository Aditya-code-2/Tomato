package com.tomato.live.restaurant.controller;

import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.restaurant.dto.RestaurantDtos;
import com.tomato.live.restaurant.service.RestaurantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/restaurants")
@Tag(name = "Restaurants & Menus", description = "Browse restaurants and manage menu items")
public class RestaurantController {

    private final RestaurantService restaurantService;

    public RestaurantController(RestaurantService restaurantService) {
        this.restaurantService = restaurantService;
    }

    @GetMapping
    @Operation(summary = "List restaurants with pagination")
    public ResponseEntity<Page<RestaurantDtos.RestaurantResponse>> list(
            @RequestParam(defaultValue = "true") boolean openOnly,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(restaurantService.listRestaurants(openOnly, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get restaurant details")
    public ResponseEntity<RestaurantDtos.RestaurantResponse> get(@PathVariable String id) {
        return ResponseEntity.ok(restaurantService.getRestaurant(id));
    }

    @GetMapping("/{id}/menu")
    @Operation(summary = "Get restaurant menu items")
    public ResponseEntity<List<RestaurantDtos.MenuItemResponse>> getMenu(
            @PathVariable String id,
            @RequestParam(defaultValue = "false") boolean includeUnavailable) {
        return ResponseEntity.ok(restaurantService.getMenu(id, includeUnavailable));
    }

    @PostMapping("/{id}/menu")
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Add a menu item to a restaurant")
    public ResponseEntity<RestaurantDtos.MenuItemResponse> addMenuItem(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @Valid @RequestBody RestaurantDtos.CreateMenuItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(restaurantService.addMenuItem(principal, id, request));
    }

    @PutMapping("/{id}/menu/{itemId}")
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Update an existing menu item")
    public ResponseEntity<RestaurantDtos.MenuItemResponse> updateMenuItem(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String itemId,
            @Valid @RequestBody RestaurantDtos.UpdateMenuItemRequest request) {
        return ResponseEntity.ok(restaurantService.updateMenuItem(principal, id, itemId, request));
    }

    @PatchMapping("/{id}/menu/{itemId}/availability")
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Toggle menu item availability (In Stock / Sold Out)")
    public ResponseEntity<RestaurantDtos.MenuItemResponse> setAvailability(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String itemId,
            @RequestBody RestaurantDtos.AvailabilityPatchRequest request) {
        return ResponseEntity.ok(
                restaurantService.setMenuItemAvailability(principal, id, itemId, request.available()));
    }

    @DeleteMapping("/{id}/menu/{itemId}")
    @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
    @Operation(summary = "Delete a menu item (archives as unavailable if used in past orders)")
    public ResponseEntity<java.util.Map<String, String>> deleteMenuItem(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String itemId) {
        String outcome = restaurantService.deleteMenuItem(principal, id, itemId);
        return ResponseEntity.ok(java.util.Map.of("status", outcome, "item_id", itemId));
    }
}
