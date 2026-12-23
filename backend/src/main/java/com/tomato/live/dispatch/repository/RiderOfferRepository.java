package com.tomato.live.dispatch.repository;

import com.tomato.live.dispatch.entity.OfferStatus;
import com.tomato.live.dispatch.entity.RiderOffer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RiderOfferRepository extends JpaRepository<RiderOffer, String> {

    @Query("""
            SELECT o FROM RiderOffer o
            WHERE o.rider.id = :riderId
              AND o.status = :status
              AND o.expiresAt > :now
            ORDER BY o.createdAt ASC
            """)
    List<RiderOffer> findActiveOffersForRider(@Param("riderId") String riderId,
                                              @Param("status") OfferStatus status,
                                              @Param("now") Instant now);

    @Query("""
            SELECT o.order.id FROM RiderOffer o
            WHERE o.id = :offerId
            """)
    Optional<String> findOrderIdByOfferId(@Param("offerId") String offerId);

    @Query("""
            SELECT o.rider.id FROM RiderOffer o
            WHERE o.order.id = :orderId
            """)
    List<String> findOfferedRiderIdsForOrder(@Param("orderId") String orderId);

    boolean existsByOrderIdAndStatus(String orderId, OfferStatus status);

    @Query("""
            SELECT o.id FROM RiderOffer o
            WHERE o.status = :status AND o.expiresAt <= :now
            ORDER BY o.expiresAt ASC
            """)
    List<String> findExpiredPendingOfferIds(@Param("status") OfferStatus status,
                                            @Param("now") Instant now);

    @Query("""
            SELECT o FROM RiderOffer o
            WHERE o.order.id = :orderId AND o.status = :status
            """)
    List<RiderOffer> findByOrderIdAndStatus(@Param("orderId") String orderId,
                                            @Param("status") OfferStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE RiderOffer o
            SET o.status = 'ACCEPTED', o.respondedAt = :now
            WHERE o.id = :offerId
              AND o.order.id = :orderId
              AND o.rider.id = :riderId
              AND o.status = 'PENDING'
              AND o.expiresAt > :now
            """)
    int acceptIfPendingAndUnexpired(@Param("offerId") String offerId,
                                    @Param("orderId") String orderId,
                                    @Param("riderId") String riderId,
                                    @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE RiderOffer o
            SET o.status = 'REJECTED', o.respondedAt = :now
            WHERE o.id = :offerId
              AND o.order.id = :orderId
              AND o.rider.id = :riderId
              AND o.status = 'PENDING'
              AND o.expiresAt > :now
            """)
    int rejectIfPendingAndUnexpired(@Param("offerId") String offerId,
                                    @Param("orderId") String orderId,
                                    @Param("riderId") String riderId,
                                    @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE RiderOffer o
            SET o.status = 'EXPIRED', o.respondedAt = :now
            WHERE o.id = :offerId
              AND o.status = 'PENDING'
              AND o.expiresAt <= :now
            """)
    int expireIfPendingAndPastDue(@Param("offerId") String offerId,
                                  @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE RiderOffer o
            SET o.status = 'CANCELLED', o.respondedAt = :now
            WHERE o.id = :offerId
              AND o.status = 'PENDING'
            """)
    int cancelIfPending(@Param("offerId") String offerId,
                        @Param("now") Instant now);
}
