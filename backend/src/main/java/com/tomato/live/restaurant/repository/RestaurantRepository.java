package com.tomato.live.restaurant.repository;

import com.tomato.live.restaurant.entity.Restaurant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RestaurantRepository extends JpaRepository<Restaurant, String> {
    Optional<Restaurant> findFirstByUserId(String userId);
    Page<Restaurant> findByOpenTrue(Pageable pageable);
}
