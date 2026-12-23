package com.tomato.live.payment.repository;

import com.tomato.live.payment.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, String> {
    List<Payment> findByOrderIdOrderByCreatedAtDesc(String orderId);
    Optional<Payment> findFirstByOrderIdOrderByCreatedAtDesc(String orderId);
    Optional<Payment> findByProviderPaymentId(String providerPaymentId);
}
