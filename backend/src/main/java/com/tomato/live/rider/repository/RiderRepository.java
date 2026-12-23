package com.tomato.live.rider.repository;

import com.tomato.live.rider.entity.Rider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RiderRepository extends JpaRepository<Rider, String> {

    Optional<Rider> findByUserId(String userId);

    /**
     * Atomically reserves 1 offer slot on an ONLINE rider without exceeding capacity.
     * Returns 1 if reserved, 0 if rider is offline or at full commitment (active + reserved >= capacity).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Rider r
            SET r.reservedOffers = r.reservedOffers + 1,
                r.version = r.version + 1
            WHERE r.id = :riderId
              AND r.availability = 'ONLINE'
              AND (r.activeDeliveries + r.reservedOffers) < r.capacity
            """)
    int reserveOfferSlot(@Param("riderId") String riderId);

    /**
     * Atomically promotes 1 reserved offer slot into 1 active delivery commitment.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Rider r
            SET r.activeDeliveries = r.activeDeliveries + 1,
                r.reservedOffers = r.reservedOffers - 1,
                r.version = r.version + 1
            WHERE r.id = :riderId
              AND r.reservedOffers > 0
              AND r.activeDeliveries < r.capacity
            """)
    int promoteReservationToActive(@Param("riderId") String riderId);

    /**
     * Atomically releases 1 reserved offer slot on reject/expire/cancel.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Rider r
            SET r.reservedOffers = r.reservedOffers - 1,
                r.version = r.version + 1
            WHERE r.id = :riderId
              AND r.reservedOffers > 0
            """)
    int releaseReservedOfferSlot(@Param("riderId") String riderId);

    /**
     * Atomically releases 1 active delivery commitment on DELIVERED or admin unassignment.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Rider r
            SET r.activeDeliveries = r.activeDeliveries - 1,
                r.version = r.version + 1
            WHERE r.id = :riderId
              AND r.activeDeliveries > 0
            """)
    int releaseActiveDeliverySlot(@Param("riderId") String riderId);
}
