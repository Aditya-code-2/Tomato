package com.tomato.live.payment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "webhook_events")
public class WebhookEvent {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @Column(name = "provider_event_id", length = 128, nullable = false, unique = true)
    private String providerEventId;

    @Column(name = "event_type", length = 64, nullable = false)
    private String eventType;

    @Column(name = "signature_header", length = 255)
    private String signatureHeader;

    @Column(name = "signature_valid", nullable = false)
    private boolean signatureValid;

    @Column(name = "payload", columnDefinition = "JSON", nullable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "process_status", length = 24, nullable = false)
    private WebhookProcessStatus processStatus = WebhookProcessStatus.RECEIVED;

    @Column(name = "error_message", length = 255)
    private String errorMessage;

    @Column(name = "received_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "processed_at", columnDefinition = "DATETIME(3)")
    private Instant processedAt;

    protected WebhookEvent() {}

    public WebhookEvent(String id,
                        String providerEventId,
                        String eventType,
                        String signatureHeader,
                        boolean signatureValid,
                        String payload,
                        WebhookProcessStatus processStatus,
                        String errorMessage,
                        Instant receivedAt,
                        Instant processedAt) {
        this.id = id;
        this.providerEventId = providerEventId;
        this.eventType = eventType;
        this.signatureHeader = signatureHeader;
        this.signatureValid = signatureValid;
        this.payload = payload;
        this.processStatus = processStatus;
        this.errorMessage = errorMessage;
        this.receivedAt = receivedAt;
        this.processedAt = processedAt;
    }

    public String getId() { return id; }
    public String getProviderEventId() { return providerEventId; }
    public String getEventType() { return eventType; }
    public boolean isSignatureValid() { return signatureValid; }
    public WebhookProcessStatus getProcessStatus() { return processStatus; }
    public void setProcessStatus(WebhookProcessStatus processStatus) { this.processStatus = processStatus; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getProcessedAt() { return processedAt; }
    public void setProcessedAt(Instant processedAt) { this.processedAt = processedAt; }
}
