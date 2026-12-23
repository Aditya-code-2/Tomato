package com.tomato.live.support.repository;

import com.tomato.live.support.entity.SupportConversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SupportConversationRepository extends JpaRepository<SupportConversation, String> {
    List<SupportConversation> findByCustomerIdOrderByUpdatedAtDesc(String customerId);
}
