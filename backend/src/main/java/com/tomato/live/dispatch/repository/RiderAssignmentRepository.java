package com.tomato.live.dispatch.repository;

import com.tomato.live.dispatch.entity.AssignmentStatus;
import com.tomato.live.dispatch.entity.RiderAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RiderAssignmentRepository extends JpaRepository<RiderAssignment, String> {

    @Query("""
            SELECT a FROM RiderAssignment a
            WHERE a.order.id = :orderId
              AND a.status IN ('ASSIGNED', 'PICKED_UP')
            """)
    Optional<RiderAssignment> findActiveByOrderId(@Param("orderId") String orderId);

    List<RiderAssignment> findByRiderIdAndStatusIn(String riderId, List<AssignmentStatus> statuses);
}
