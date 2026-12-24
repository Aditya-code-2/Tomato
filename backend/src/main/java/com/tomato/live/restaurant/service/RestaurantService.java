package com.tomato.live.restaurant.service;

import com.tomato.live.auth.security.OwnershipGuard;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.common.util.IdGenerator;
import com.tomato.live.restaurant.dto.RestaurantDtos;
import com.tomato.live.restaurant.entity.Restaurant;
import com.tomato.live.restaurant.entity.RestaurantMenuItem;
import com.tomato.live.restaurant.repository.RestaurantMenuItemRepository;
import com.tomato.live.restaurant.repository.RestaurantRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.util.List;

@Service
public class RestaurantService {

    private final RestaurantRepository restaurantRepository;
    private final RestaurantMenuItemRepository menuItemRepository;
    private final OwnershipGuard ownershipGuard;

    public RestaurantService(RestaurantRepository restaurantRepository,
                             RestaurantMenuItemRepository menuItemRepository,
                             OwnershipGuard ownershipGuard) {
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
        this.ownershipGuard = ownershipGuard;
    }

    @Transactional(readOnly = true)
    public Page<RestaurantDtos.RestaurantResponse> listRestaurants(boolean openOnly, Pageable pageable) {
        Page<Restaurant> page = openOnly
                ? restaurantRepository.findByOpenTrue(pageable)
                : restaurantRepository.findAll(pageable);
        return page.map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public RestaurantDtos.RestaurantResponse getRestaurant(String restaurantId) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("RESTAURANT_NOT_FOUND", "Restaurant not found"));
        return toResponse(restaurant);
    }

    @Transactional(readOnly = true)
    public List<RestaurantDtos.MenuItemResponse> getMenu(String restaurantId, boolean includeUnavailable) {
        if (!restaurantRepository.existsById(restaurantId)) {
            throw new ResourceNotFoundException("RESTAURANT_NOT_FOUND", "Restaurant not found");
        }
        List<RestaurantMenuItem> items = includeUnavailable
                ? menuItemRepository.findByRestaurantIdOrderByCategoryAscNameAsc(restaurantId)
                : menuItemRepository.findByRestaurantIdAndAvailableTrueOrderByCategoryAscNameAsc(restaurantId);
        return items.stream().map(this::toMenuResponse).toList();
    }

    @Transactional
    public RestaurantDtos.MenuItemResponse addMenuItem(UserPrincipal principal,
                                                       String restaurantId,
                                                       RestaurantDtos.CreateMenuItemRequest request) {
        ownershipGuard.requireRestaurantSelfOrAdmin(principal, restaurantId);
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("RESTAURANT_NOT_FOUND", "Restaurant not found"));

        boolean available = request.available() == null || request.available();
        RestaurantMenuItem item = new RestaurantMenuItem(
                IdGenerator.nextId(),
                restaurant,
                request.name().trim(),
                request.description(),
                request.price().setScale(2, RoundingMode.HALF_UP),
                available,
                request.category(),
                request.imageUrl()
        );
        return toMenuResponse(menuItemRepository.save(item));
    }

    @Transactional
    public RestaurantDtos.MenuItemResponse updateMenuItem(UserPrincipal principal,
                                                          String restaurantId,
                                                          String itemId,
                                                          RestaurantDtos.UpdateMenuItemRequest request) {
        ownershipGuard.requireRestaurantSelfOrAdmin(principal, restaurantId);
        RestaurantMenuItem item = menuItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("MENU_ITEM_NOT_FOUND", "Menu item not found"));
        if (!item.getRestaurant().getId().equals(restaurantId)) {
            throw new ForbiddenException("FORBIDDEN_MENU_ITEM", "Menu item does not belong to this restaurant");
        }

        if (request.name() != null && !request.name().isBlank()) {
            item.setName(request.name().trim());
        }
        if (request.description() != null) {
            item.setDescription(request.description().trim());
        }
        if (request.price() != null) {
            item.setPrice(request.price().setScale(2, RoundingMode.HALF_UP));
        }
        if (request.category() != null) {
            item.setCategory(request.category().trim());
        }
        if (request.imageUrl() != null) {
            item.setImageUrl(request.imageUrl().trim().isEmpty() ? null : request.imageUrl().trim());
        }
        if (request.available() != null) {
            item.setAvailable(request.available());
        }
        return toMenuResponse(menuItemRepository.save(item));
    }

    @Transactional
    public RestaurantDtos.MenuItemResponse setMenuItemAvailability(UserPrincipal principal,
                                                                   String restaurantId,
                                                                   String itemId,
                                                                   boolean available) {
        ownershipGuard.requireRestaurantSelfOrAdmin(principal, restaurantId);
        RestaurantMenuItem item = menuItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("MENU_ITEM_NOT_FOUND", "Menu item not found"));
        if (!item.getRestaurant().getId().equals(restaurantId)) {
            throw new ForbiddenException("FORBIDDEN_MENU_ITEM", "Menu item does not belong to this restaurant");
        }
        item.setAvailable(available);
        return toMenuResponse(menuItemRepository.save(item));
    }

    @Transactional
    public String deleteMenuItem(UserPrincipal principal, String restaurantId, String itemId) {
        ownershipGuard.requireRestaurantSelfOrAdmin(principal, restaurantId);
        RestaurantMenuItem item = menuItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("MENU_ITEM_NOT_FOUND", "Menu item not found"));
        if (!item.getRestaurant().getId().equals(restaurantId)) {
            throw new ForbiddenException("FORBIDDEN_MENU_ITEM", "Menu item does not belong to this restaurant");
        }
        try {
            menuItemRepository.delete(item);
            menuItemRepository.flush();
            return "deleted";
        } catch (DataIntegrityViolationException ex) {
            // Dish is referenced by historical orders -> soft-archive instead of crashing with 500
            item.setAvailable(false);
            menuItemRepository.save(item);
            return "archived_unavailable";
        }
    }

    private RestaurantDtos.RestaurantResponse toResponse(Restaurant r) {
        return new RestaurantDtos.RestaurantResponse(
                r.getId(),
                r.getName(),
                r.getLat(),
                r.getLng(),
                r.getAvgPrepMinutes(),
                r.isOpen(),
                r.getAddress()
        );
    }

    private RestaurantDtos.MenuItemResponse toMenuResponse(RestaurantMenuItem item) {
        return new RestaurantDtos.MenuItemResponse(
                item.getId(),
                item.getRestaurant().getId(),
                item.getName(),
                item.getDescription(),
                item.getPrice(),
                item.isAvailable(),
                item.getCategory(),
                item.getImageUrl()
        );
    }
}
