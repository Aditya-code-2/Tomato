package com.tomato.live.payment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.BadRequestException;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.common.util.IdGenerator;
import com.tomato.live.dispatch.service.OutboxWriter;
import com.tomato.live.order.entity.DeliveryTrackingEvent;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.repository.DeliveryTrackingEventRepository;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.order.service.OrderService;
import com.tomato.live.payment.dto.PaymentDtos;
import com.tomato.live.payment.entity.Payment;
import com.tomato.live.payment.entity.PaymentRecordStatus;
import com.tomato.live.payment.entity.WebhookEvent;
import com.tomato.live.payment.entity.WebhookProcessStatus;
import com.tomato.live.payment.repository.PaymentRepository;
import com.tomato.live.payment.repository.WebhookEventRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final String EVENT_SUCCEEDED = "payment.succeeded";
    private static final String EVENT_FAILED = "payment.failed";
    private static final int MAX_WEBHOOK_BYTES = 262_144; // 256 KB

    private final WebhookSignatureVerifier signatureVerifier;
    private final WebhookEventRepository webhookEventRepository;
    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final DeliveryTrackingEventRepository trackingEventRepository;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public PaymentService(WebhookSignatureVerifier signatureVerifier,
                          WebhookEventRepository webhookEventRepository,
                          PaymentRepository paymentRepository,
                          OrderRepository orderRepository,
                          OrderService orderService,
                          DeliveryTrackingEventRepository trackingEventRepository,
                          OutboxWriter outboxWriter,
                          ObjectMapper objectMapper,
                          Validator validator,
                          Clock clock,
                          TransactionTemplate transactionTemplate) {
        this.signatureVerifier = signatureVerifier;
        this.webhookEventRepository = webhookEventRepository;
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.orderService = orderService;
        this.trackingEventRepository = trackingEventRepository;
        this.outboxWriter = outboxWriter;
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
    }

    public PaymentDtos.WebhookAckResponse processWebhook(String signatureHeader, byte[] rawBody) {
        if (rawBody == null || rawBody.length == 0) {
            throw new BadRequestException("EMPTY_WEBHOOK_BODY", "Webhook request body must not be empty");
        }
        if (rawBody.length > MAX_WEBHOOK_BYTES) {
            throw new BadRequestException("WEBHOOK_BODY_TOO_LARGE", "Webhook payload exceeds 256 KB limit");
        }

        // 1. Verify HMAC-SHA256 over RAW request bytes before parsing JSON.
        //    Invalid/expired signatures are rejected immediately without writing a blocking event ID.
        signatureVerifier.verifyOrThrow(signatureHeader, rawBody);

        // 2. Parse & validate payload
        String rawJson = new String(rawBody, StandardCharsets.UTF_8);
        PaymentDtos.PaymentWebhookPayload payload;
        try {
            payload = objectMapper.readValue(rawBody, PaymentDtos.PaymentWebhookPayload.class);
        } catch (Exception ex) {
            throw new BadRequestException("MALFORMED_WEBHOOK_JSON", "Invalid payment webhook JSON payload");
        }

        Set<ConstraintViolation<PaymentDtos.PaymentWebhookPayload>> violations = validator.validate(payload);
        if (!violations.isEmpty()) {
            String msg = violations.iterator().next().getPropertyPath() + " " + violations.iterator().next().getMessage();
            throw new BadRequestException("INVALID_WEBHOOK_PAYLOAD", "Invalid webhook payload: " + msg);
        }

        String eventId = payload.id().trim();
        String orderId = payload.data().orderId().trim();
        String eventType = payload.type().trim();
        Instant now = clock.instant();

        // 3. Claim provider_event_id atomically in its OWN short transaction.
        //    A unique-constraint collision rolls back only this claim tx — NEVER poisoning an outer tx.
        String claimedWebhookRowId;
        try {
            claimedWebhookRowId = transactionTemplate.execute(status -> {
                if (webhookEventRepository.findByProviderEventId(eventId).isPresent()) {
                    return null;
                }
                WebhookEvent created = new WebhookEvent(
                        IdGenerator.nextId(),
                        eventId,
                        eventType,
                        truncate(signatureHeader, 255),
                        true,
                        rawJson,
                        WebhookProcessStatus.RECEIVED,
                        null,
                        now,
                        null
                );
                webhookEventRepository.saveAndFlush(created);
                return created.getId();
            });
        } catch (DataIntegrityViolationException ex) {
            log.info("Concurrent duplicate webhook detected for eventId={}", eventId);
            return new PaymentDtos.WebhookAckResponse("already_processed", eventId, orderId, null, null);
        }

        if (claimedWebhookRowId == null) {
            log.info("Duplicate webhook ignored idempotently: eventId={}", eventId);
            return new PaymentDtos.WebhookAckResponse("already_processed", eventId, orderId, null, null);
        }

        // 4. Process business transition in a separate transaction (auditing failures cleanly).
        try {
            return transactionTemplate.execute(status ->
                    applyWebhookEvent(claimedWebhookRowId, eventId, eventType, orderId, payload.data().amount(), now));
        } catch (BadRequestException | ResourceNotFoundException ex) {
            transactionTemplate.executeWithoutResult(status ->
                    webhookEventRepository.findById(claimedWebhookRowId)
                            .ifPresent(ev -> markEventFailed(ev, ex.getMessage(), now)));
            throw ex;
        }
    }

    private PaymentDtos.WebhookAckResponse applyWebhookEvent(String webhookRowId,
                                                             String eventId,
                                                             String eventType,
                                                             String orderId,
                                                             BigDecimal webhookAmount,
                                                             Instant now) {
        WebhookEvent event = webhookEventRepository.findById(webhookRowId).orElseThrow();

        if (!EVENT_SUCCEEDED.equals(eventType) && !EVENT_FAILED.equals(eventType)) {
            event.setProcessStatus(WebhookProcessStatus.IGNORED);
            event.setProcessedAt(now);
            webhookEventRepository.save(event);
            return new PaymentDtos.WebhookAckResponse("ignored", eventId, orderId, null, null);
        }

        // Lock order row for transactional consistency
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found for webhook"));

        // Validate exact monetary amount (500 == 500.00)
        if (order.getTotalAmount().compareTo(webhookAmount) != 0) {
            throw new BadRequestException("PAYMENT_AMOUNT_MISMATCH",
                    "Webhook amount does not match order total");
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId())
                .orElseGet(() -> paymentRepository.save(
                        new Payment(IdGenerator.nextId(), order, order.getTotalAmount(), order.getCurrency())));

        if (EVENT_SUCCEEDED.equals(eventType)) {
            if (payment.getStatus() != PaymentRecordStatus.SUCCEEDED) {
                payment.setStatus(PaymentRecordStatus.SUCCEEDED);
                payment.setProviderPaymentId(eventId);
                payment.setPaidAt(now);
                paymentRepository.save(payment);

                orderService.markPaymentSucceededAndAcceptIfPlaced(order, now);
                orderRepository.save(order);

                outboxWriter.recordEvent(
                        "ORDER",
                        order.getId(),
                        "PAYMENT_SUCCEEDED",
                        "PAYMENT_SUCCEEDED:" + eventId,
                        Map.of(
                                "order_id", order.getId(),
                                "payment_event_id", eventId,
                                "amount", webhookAmount,
                                "order_status", order.getStatus().name()
                        )
                );
            }
            event.setProcessStatus(WebhookProcessStatus.PROCESSED);
            event.setProcessedAt(now);
            webhookEventRepository.save(event);

            log.info("Processed payment.succeeded event={} order={} amount={} -> orderStatus={}",
                    eventId, order.getId(), webhookAmount, order.getStatus());

            return new PaymentDtos.WebhookAckResponse(
                    "processed",
                    eventId,
                    order.getId(),
                    order.getPaymentStatus().name(),
                    order.getStatus().name()
            );
        }

        // payment.failed
        if (payment.getStatus() != PaymentRecordStatus.SUCCEEDED) {
            payment.setStatus(PaymentRecordStatus.FAILED);
            payment.setProviderPaymentId(eventId);
            paymentRepository.save(payment);

            order.setPaymentStatus(PaymentStatus.FAILED);
            orderRepository.save(order);

            trackingEventRepository.save(new DeliveryTrackingEvent(
                    order,
                    null,
                    "PAYMENT_FAILED",
                    order.getStatus().name(),
                    order.getStatus().name(),
                    "{\"payment_event_id\":\"" + eventId + "\"}",
                    now
            ));
        }

        event.setProcessStatus(WebhookProcessStatus.PROCESSED);
        event.setProcessedAt(now);
        webhookEventRepository.save(event);

        log.info("Processed payment.failed event={} order={}", eventId, order.getId());
        return new PaymentDtos.WebhookAckResponse(
                "processed",
                eventId,
                order.getId(),
                order.getPaymentStatus().name(),
                order.getStatus().name()
        );
    }

    /**
     * Convenience lookup for customer/restaurant/admin payment state.
     */
    @Transactional(readOnly = true)
    public PaymentDtos.PaymentSummaryResponse getLatestPaymentForOrder(UserPrincipal principal, String orderId) {
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));

        if (principal.role() != Role.ADMIN
                && !order.getCustomer().getId().equals(principal.actorId())
                && !order.getRestaurant().getId().equals(principal.actorId())) {
            throw new ForbiddenException("FORBIDDEN_PAYMENT_ACCESS", "Cannot view payment for this order");
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "No payment record for order"));

        return new PaymentDtos.PaymentSummaryResponse(
                payment.getId(),
                orderId,
                payment.getProviderPaymentId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus().name()
        );
    }

    private void markEventFailed(WebhookEvent event, String error, Instant now) {
        event.setProcessStatus(WebhookProcessStatus.FAILED);
        event.setErrorMessage(truncate(error, 255));
        event.setProcessedAt(now);
        webhookEventRepository.save(event);
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
