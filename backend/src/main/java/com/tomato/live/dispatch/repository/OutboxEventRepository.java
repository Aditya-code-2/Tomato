package com.tomato.live.dispatch.repository;

import com.tomato.live.dispatch.entity.OutboxEvent;
import com.tomato.live.dispatch.entity.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    List<OutboxEvent> findByAggregateIdOrderByIdAsc(String aggregateId);

    long countByStatus(OutboxStatus status);

    /**
     * Multi-worker safe outbox polling using MySQL 8 / MariaDB 10.6+ FOR UPDATE SKIP LOCKED.
     * Prevents two relay instances from claiming the same pending row simultaneously.
     */
    @Query(value = """
            SELECT * FROM outbox_events
            WHERE status = 'PENDING'
              AND available_at <= :now
            ORDER BY id ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> claimPendingBatch(@Param("now") Instant now, @Param("batchSize") int batchSize);
}
