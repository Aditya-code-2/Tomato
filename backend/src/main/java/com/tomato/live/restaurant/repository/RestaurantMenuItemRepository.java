package com.tomato.live.restaurant.repository;

import com.tomato.live.restaurant.entity.RestaurantMenuItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface RestaurantMenuItemRepository extends JpaRepository<RestaurantMenuItem, String> {
    List<RestaurantMenuItem> findByRestaurantIdAndAvailableTrueOrderByCategoryAscNameAsc(String restaurantId);
    List<RestaurantMenuItem> findByRestaurantIdOrderByCategoryAscNameAsc(String restaurantId);
    List<RestaurantMenuItem> findByRestaurantIdAndIdIn(String restaurantId, Collection<String> ids);
}
