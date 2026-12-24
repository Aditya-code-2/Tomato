package com.tomato.live.support.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.BadRequestException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.common.util.IdGenerator;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.customer.entity.Customer;
import com.tomato.live.customer.repository.CustomerRepository;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.support.dto.SupportDtos;
import com.tomato.live.support.entity.SupportConversation;
import com.tomato.live.support.entity.SupportMessage;
import com.tomato.live.support.repository.SupportConversationRepository;
import com.tomato.live.support.repository.SupportMessageRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class SupportService {

    private final SupportToolExecutor toolExecutor;
    private final SupportConversationRepository conversationRepository;
    private final SupportMessageRepository messageRepository;
    private final CustomerRepository customerRepository;
    private final OrderRepository orderRepository;
    private final RedisGeoService redisGeoService;
    private final OpenAiCompatibleLlmClient llmClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public SupportService(SupportToolExecutor toolExecutor,
                          SupportConversationRepository conversationRepository,
                          SupportMessageRepository messageRepository,
                          CustomerRepository customerRepository,
                          OrderRepository orderRepository,
                          RedisGeoService redisGeoService,
                          OpenAiCompatibleLlmClient llmClient,
                          ObjectMapper objectMapper,
                          Clock clock) {
        this.toolExecutor = toolExecutor;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.customerRepository = customerRepository;
        this.orderRepository = orderRepository;
        this.redisGeoService = redisGeoService;
        this.llmClient = llmClient;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public SupportDtos.AskSupportResponse ask(UserPrincipal principal, SupportDtos.AskSupportRequest request) {
        String orderId = resolveOrderIdOrNull(principal, request.orderId());
        if (orderId == null) {
            // Friendly grounded response when customer has no orders yet (instead of 404 crash)
            return new SupportDtos.AskSupportResponse(
                    IdGenerator.nextId(),
                    null,
                    "You don't have any active orders yet! Browse kitchens on the Customer Portal, add dishes to your cart, and place an order — I'll track live status, rider GPS, ETA, and delays right here.",
                    "NONE",
                    llmClient.providerName(),
                    true,
                    List.of()
            );
        }
        Order order = toolExecutor.loadAuthorizedOrder(principal, orderId);

        RedisGeoService.RiderPresenceSnapshot presence = null;
        if (order.getAssignedRider() != null) {
            presence = redisGeoService.getRiderPresence(order.getAssignedRider().getId()).orElse(null);
        }

        // Execute all 5 read-only grounded tools before synthesizing answer
        Map<String, Object> details = toolExecutor.getOrderDetails(order);
        Map<String, Object> status = toolExecutor.getOrderStatus(order);
        Map<String, Object> riderLoc = toolExecutor.getRiderLocation(order, presence);
        Map<String, Object> eta = toolExecutor.calculateETA(order, presence);
        DelayClassifier.DelayClassification delay = toolExecutor.classifyDelay(order, presence);

        List<SupportDtos.ToolEvidence> evidence = List.of(
                new SupportDtos.ToolEvidence("getOrderDetails", details),
                new SupportDtos.ToolEvidence("getOrderStatus", status),
                new SupportDtos.ToolEvidence("getRiderLocation", riderLoc),
                new SupportDtos.ToolEvidence("calculateETA", eta),
                new SupportDtos.ToolEvidence("classifyDelay", Map.of(
                        "category", delay.category().name(),
                        "reason", delay.reason()
                ))
        );

        String answer = llmClient.synthesizeAnswer(request.question(), details, status, riderLoc, eta, delay);

        Instant now = clock.instant();
        SupportConversation conv = resolveOrCreateConversation(order, request.conversationId(), delay);
        conv.setDelayCategory(delay.category());
        conversationRepository.save(conv);

        messageRepository.save(new SupportMessage(conv, "USER", request.question().trim(), null, now));
        messageRepository.save(new SupportMessage(conv, "ASSISTANT", answer, toJson(evidence), now));

        return new SupportDtos.AskSupportResponse(
                conv.getId(),
                order.getId(),
                answer,
                delay.category().name(),
                llmClient.providerName(),
                true,
                evidence
        );
    }

    private String resolveOrderIdOrNull(UserPrincipal principal, String suppliedOrderId) {
        if (suppliedOrderId != null && !suppliedOrderId.isBlank()) {
            return suppliedOrderId.trim();
        }
        if (principal.role() != Role.CUSTOMER) {
            throw new BadRequestException("ORDER_ID_REQUIRED", "order_id is required");
        }
        return orderRepository.findByCustomerIdOrderByCreatedAtDesc(principal.actorId(), PageRequest.of(0, 1))
                .stream()
                .findFirst()
                .map(Order::getId)
                .orElse(null);
    }

    private SupportConversation resolveOrCreateConversation(Order order,
                                                            String conversationId,
                                                            DelayClassifier.DelayClassification delay) {
        if (conversationId != null && !conversationId.isBlank()) {
            return conversationRepository.findById(conversationId.trim())
                    .filter(c -> c.getCustomer().getId().equals(order.getCustomer().getId()))
                    .orElseGet(() -> new SupportConversation(
                            IdGenerator.nextId(), order.getCustomer(), order, delay.category()));
        }
        Customer customer = order.getCustomer();
        return new SupportConversation(IdGenerator.nextId(), customer, order, delay.category());
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return "[]";
        }
    }
}
