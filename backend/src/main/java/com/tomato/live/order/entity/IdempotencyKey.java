package com.tomato.live.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(
        name = "idempotency_keys",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_idempotency_actor_endpoint_key",
                columnNames = {"actor_id", "endpoint", "idem_key"}
        )
)
public class IdempotencyKey {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @Column(name = "actor_id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String actorId;

    @Column(name = "idem_key", length = 64, nullable = false)
    private String idemKey;

    @Column(name = "endpoint", length = 64, nullable = false)
    private String endpoint;

    @Column(name = "request_hash", length = 128, nullable = false)
    private String requestHash;

    @Column(name = "response_status", nullable = false)
    private int responseStatus;

    @Column(name = "response_body", columnDefinition = "JSON")
    private String responseBody;

    @Column(name = "expires_at", columnDefinition = "DATETIME(3)", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    protected IdempotencyKey() {}

    public IdempotencyKey(String id,
                          String actorId,
                          String idemKey,
                          String endpoint,
                          String requestHash,
                          int responseStatus,
                          String responseBody,
                          Instant expiresAt,
                          Instant createdAt) {
        this.id = id;
        this.actorId = actorId;
        this.idemKey = idemKey;
        this.endpoint = endpoint;
        this.requestHash = requestHash;
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }
    public String getActorId() { return actorId; }
    public String getIdemKey() { return idemKey; }
    public String getEndpoint() { return endpoint; }
    public String getRequestHash() { return requestHash; }
    public int getResponseStatus() { return responseStatus; }
    public String getResponseBody() { return responseBody; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCreatedAt() { return createdAt; }
}
