package com.tomato.live.dispatch.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ topology for asynchronous dispatch.
 * Uses separate fixed-TTL dead-letter retry/expiry queues to prevent head-of-line blocking.
 */
@Configuration
@ConditionalOnProperty(prefix = "tomato.dispatch.amqp", name = "enabled", havingValue = "true")
public class RabbitMqDispatchConfig {

    public static final String EXCHANGE = "tomato.dispatch.exchange";
    public static final String DLX_EXCHANGE = "tomato.dispatch.dlx";

    public static final String Q_ORDER_READY = "dispatch.order-ready.q";
    public static final String RK_ORDER_READY = "order.ready";

    public static final String Q_RETRY_10S = "dispatch.retry.10s.q";
    public static final String RK_RETRY_10S = "order.retry.10s";

    public static final String Q_OFFER_EXPIRE_DELAY_30S = "dispatch.offer-expire.30s.q";
    public static final String RK_OFFER_EXPIRE_DELAY_30S = "offer.expire.delay.30s";

    public static final String Q_OFFER_EXPIRE_WORKER = "dispatch.offer-expire.worker.q";
    public static final String RK_OFFER_EXPIRE_DUE = "offer.expire.due";

    public static final String Q_DLQ = "dispatch.dlq";
    public static final String RK_DLQ = "dispatch.dead";

    @Bean
    public DirectExchange dispatchExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange dispatchDlxExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    @Bean
    public Queue orderReadyQueue() {
        return QueueBuilder.durable(Q_ORDER_READY)
                .deadLetterExchange(DLX_EXCHANGE)
                .deadLetterRoutingKey(RK_DLQ)
                .build();
    }

    @Bean
    public Queue retry10sQueue() {
        return QueueBuilder.durable(Q_RETRY_10S)
                .ttl(10_000)
                .deadLetterExchange(EXCHANGE)
                .deadLetterRoutingKey(RK_ORDER_READY)
                .build();
    }

    @Bean
    public Queue offerExpireDelay30sQueue() {
        return QueueBuilder.durable(Q_OFFER_EXPIRE_DELAY_30S)
                .ttl(30_000)
                .deadLetterExchange(EXCHANGE)
                .deadLetterRoutingKey(RK_OFFER_EXPIRE_DUE)
                .build();
    }

    @Bean
    public Queue offerExpireWorkerQueue() {
        return QueueBuilder.durable(Q_OFFER_EXPIRE_WORKER)
                .deadLetterExchange(DLX_EXCHANGE)
                .deadLetterRoutingKey(RK_DLQ)
                .build();
    }

    @Bean
    public Queue dispatchDlq() {
        return QueueBuilder.durable(Q_DLQ).build();
    }

    @Bean
    public Binding orderReadyBinding() {
        return BindingBuilder.bind(orderReadyQueue()).to(dispatchExchange()).with(RK_ORDER_READY);
    }

    @Bean
    public Binding retry10sBinding() {
        return BindingBuilder.bind(retry10sQueue()).to(dispatchExchange()).with(RK_RETRY_10S);
    }

    @Bean
    public Binding offerExpireDelayBinding() {
        return BindingBuilder.bind(offerExpireDelay30sQueue()).to(dispatchExchange()).with(RK_OFFER_EXPIRE_DELAY_30S);
    }

    @Bean
    public Binding offerExpireWorkerBinding() {
        return BindingBuilder.bind(offerExpireWorkerQueue()).to(dispatchExchange()).with(RK_OFFER_EXPIRE_DUE);
    }

    @Bean
    public Binding dlqBinding() {
        return BindingBuilder.bind(dispatchDlq()).to(dispatchDlxExchange()).with(RK_DLQ);
    }

    @Bean
    public MessageConverter jacksonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
