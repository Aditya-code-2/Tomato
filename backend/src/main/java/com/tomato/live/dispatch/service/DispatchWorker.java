package com.tomato.live.dispatch.service;

import com.tomato.live.dispatch.config.RabbitMqDispatchConfig;
import com.tomato.live.dispatch.dto.DispatchDtos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Asynchronous RabbitMQ consumers for dispatch jobs and 30s offer expiration checks.
 * Both listeners are fully idempotent.
 */
@Component
@ConditionalOnProperty(prefix = "tomato.dispatch.amqp", name = "enabled", havingValue = "true")
public class DispatchWorker {

    private static final Logger log = LoggerFactory.getLogger(DispatchWorker.class);

    private final DispatchService dispatchService;
    private final OfferService offerService;

    public DispatchWorker(DispatchService dispatchService, OfferService offerService) {
        this.dispatchService = dispatchService;
        this.offerService = offerService;
    }

    @RabbitListener(queues = RabbitMqDispatchConfig.Q_ORDER_READY)
    public void onOrderReady(DispatchDtos.DispatchMessage message) {
        log.debug("Received dispatch job for order {} (attempt={})", message.orderId(), message.attempt());
        dispatchService.dispatchOrder(message.orderId());
    }

    @RabbitListener(queues = RabbitMqDispatchConfig.Q_OFFER_EXPIRE_WORKER)
    public void onOfferExpireDue(DispatchDtos.OfferExpiryMessage message) {
        log.debug("Received expiry check for offer {} (order={})", message.offerId(), message.orderId());
        offerService.expireOffer(message.offerId());
    }
}
