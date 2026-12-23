package com.tomato.live.dispatch.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.dispatch.entity.OutboxEvent;
import com.tomato.live.dispatch.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;

/**
 * Transactional Outbox writer.
 * MUST execute inside an existing business transaction (MANDATORY) so domain state
 * and the outbox event commit or roll back atomically.
 */
@Service
public class OutboxWriter {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OutboxWriter(OutboxEventRepository outboxEventRepository, ObjectMapper objectMapper, Clock clock) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent recordEvent(String aggregateType,
                                   String aggregateId,
                                   String eventType,
                                   String eventKey,
                                   Map<String, Object> payload) {
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize outbox payload for " + eventKey, ex);
        }
        OutboxEvent event = new OutboxEvent(
                aggregateType,
                aggregateId,
                eventType,
                eventKey,
                json,
                clock.instant()
        );
        return outboxEventRepository.save(event);
    }
}
