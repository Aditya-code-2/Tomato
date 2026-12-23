package com.tomato.live.payment.repository;

import com.tomato.live.payment.entity.WebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, String> {
    Optional<WebhookEvent> findByProviderEventId(String providerEventId);
    boolean existsByProviderEventId(String providerEventId);
}
