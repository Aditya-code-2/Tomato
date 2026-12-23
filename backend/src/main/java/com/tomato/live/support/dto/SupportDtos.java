package com.tomato.live.support.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

public final class SupportDtos {

    private SupportDtos() {}

    public record AskSupportRequest(
            @JsonProperty("order_id")
            @JsonAlias("orderId")
            String orderId,

            @JsonProperty("conversation_id")
            @JsonAlias("conversationId")
            String conversationId,

            @NotBlank
            @Size(max = 1000)
            String question
    ) {}

    public record ToolEvidence(
            String tool,
            Map<String, Object> result
    ) {}

    public record AskSupportResponse(
            @JsonProperty("conversation_id") String conversationId,
            @JsonProperty("order_id") String orderId,
            String answer,
            @JsonProperty("delay_category") String delayCategory,
            String provider,
            boolean grounded,
            @JsonProperty("tool_evidence") List<ToolEvidence> toolEvidence
    ) {}
}
