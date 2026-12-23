package com.tomato.live.support.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "support_messages")
public class SupportMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "BIGINT UNSIGNED")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", columnDefinition = "CHAR(36)", nullable = false)
    private SupportConversation conversation;

    @Column(name = "role", length = 16, nullable = false)
    private String role; // USER, ASSISTANT, TOOL

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Column(name = "tool_calls", columnDefinition = "JSON")
    private String toolCalls;

    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    protected SupportMessage() {}

    public SupportMessage(SupportConversation conversation, String role, String content, String toolCalls, Instant createdAt) {
        this.conversation = conversation;
        this.role = role;
        this.content = content;
        this.toolCalls = toolCalls;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public SupportConversation getConversation() { return conversation; }
    public String getRole() { return role; }
    public String getContent() { return content; }
    public String getToolCalls() { return toolCalls; }
    public Instant getCreatedAt() { return createdAt; }
}
