package com.tomato.live.order.repository;

import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    /**
     * Targeted dispatch metadata update avoiding detached-entity SELECT+merge
     * after clearing the persistence context during atomic rider reservation.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Order o
            SET o.dispatchAttempts = :attempts,
                o.currentRadiusM = :radiusM,
                o.version = o.version + 1
            WHERE o.id = :orderId
            """)
    int updateDispatchMetadata(@Param("orderId") String orderId,
                               @Param("attempts") int attempts,
                               @Param("radiusM") int radiusM);

    long countByCustomerId(String customerId);
    long countByCustomerIdAndStatus(String customerId, OrderStatus status);

    @Query("SELECT COALESCE(SUM(o.totalAmount), 0) FROM Order o WHERE o.customer.id = :customerId AND o.status = 'DELIVERED'")
    java.math.BigDecimal sumDeliveredTotalByCustomerId(@Param("customerId") String customerId);

    long countByAssignedRiderId(String riderId);
    long countByAssignedRiderIdAndStatus(String riderId, OrderStatus status);

    long countByRestaurantId(String restaurantId);
    long countByRestaurantIdAndStatus(String restaurantId, OrderStatus status);

    @Query("SELECT COALESCE(SUM(o.totalAmount), 0) FROM Order o WHERE o.restaurant.id = :restaurantId AND o.status = 'DELIVERED'")
    java.math.BigDecimal sumDeliveredTotalByRestaurantId(@Param("restaurantId") String restaurantId);
}
