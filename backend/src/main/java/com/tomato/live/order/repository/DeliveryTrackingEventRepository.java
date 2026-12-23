package com.tomato.live.order.repository;

import com.tomato.live.order.entity.DeliveryTrackingEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeliveryTrackingEventRepository extends JpaRepository<DeliveryTrackingEvent, Long> {
    List<DeliveryTrackingEvent> findByOrderIdOrderByCreatedAtAsc(String orderId);
}
