package com.tomato.live.order.repository;

import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, String> {

    @Query("""
            SELECT DISTINCT o FROM Order o
            JOIN FETCH o.customer c
            JOIN FETCH o.restaurant r
            LEFT JOIN FETCH o.assignedRider ar
            LEFT JOIN FETCH o.items i
            WHERE o.id = :id
            """)
    Optional<Order> findByIdWithDetails(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o JOIN FETCH o.customer JOIN FETCH o.restaurant LEFT JOIN FETCH o.assignedRider WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") String id);

    Page<Order> findByCustomerIdOrderByCreatedAtDesc(String customerId, Pageable pageable);

    Page<Order> findByRestaurantIdOrderByCreatedAtDesc(String restaurantId, Pageable pageable);

    Page<Order> findByAssignedRiderIdOrderByCreatedAtDesc(String riderId, Pageable pageable);

    @Query("""
            SELECT o FROM Order o
            JOIN FETCH o.restaurant r
            JOIN FETCH o.assignedRider ar
            WHERE ar.id = :riderId
              AND o.status IN ('READY', 'PICKED_UP')
            """)
    java.util.List<Order> findActiveOrdersForRider(@Param("riderId") String riderId);

    Page<Order> findByStatusOrderByCreatedAtDesc(OrderStatus status, Pageable pageable);

    Page<Order> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
