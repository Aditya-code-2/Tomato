package com.tomato.live.order.repository;

import com.tomato.live.order.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, String> {
    Optional<IdempotencyKey> findByActorIdAndEndpointAndIdemKey(String actorId, String endpoint, String idemKey);
}
