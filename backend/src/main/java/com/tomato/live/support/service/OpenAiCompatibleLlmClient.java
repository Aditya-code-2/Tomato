package com.tomato.live.support.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Provider-independent OpenAI-compatible chat-completions client (works with OpenAI,
 * Gemini OpenAI-compat, Groq, Ollama, vLLM). Automatically falls back to the deterministic
 * tool-grounded synthesizer if unconfigured, timed out, or unavailable.
 */
@Component
public class OpenAiCompatibleLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleLlmClient.class);

    private final String provider;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final DeterministicSupportLlmClient fallback;
    private final ObjectMapper objectMapper;

    public OpenAiCompatibleLlmClient(
            @Value("${LLM_PROVIDER:deterministic}") String provider,
            @Value("${LLM_API_BASE_URL:}") String baseUrl,
            @Value("${LLM_API_KEY:}") String apiKey,
            @Value("${LLM_MODEL:gpt-4o-mini}") String model,
            DeterministicSupportLlmClient fallback,
            ObjectMapper objectMapper) {
        this.provider = provider;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.fallback = fallback;
        this.objectMapper = objectMapper;
    }

    @Override
    public String providerName() {
        return isExternalEnabled() ? provider : fallback.providerName();
    }

    @Override
    public String synthesizeAnswer(String question,
                                   Map<String, Object> orderDetails,
                                   Map<String, Object> orderStatus,
                                   Map<String, Object> riderLocation,
                                   Map<String, Object> eta,
                                   DelayClassifier.DelayClassification delay) {
        if (!isExternalEnabled()) {
            return fallback.synthesizeAnswer(question, orderDetails, orderStatus, riderLocation, eta, delay);
        }

        try {
            String context = objectMapper.writeValueAsString(Map.of(
                    "getOrderDetails", orderDetails,
                    "getOrderStatus", orderStatus,
                    "getRiderLocation", riderLocation,
                    "calculateETA", eta,
                    "classifyDelay", Map.of("category", delay.category().name(), "reason", delay.reason())
            ));

            String systemPrompt = """
                    You are Tomato Live's customer support assistant.
                    Answer ONLY using the verified JSON tool outputs provided.
                    NEVER invent or guess order status, rider location, or ETA.
                    If rider location or ETA is null/unavailable, clearly tell the customer it is unavailable.
                    Keep the response concise and helpful (2-4 sentences).
                    """;

            RestClient client = RestClient.builder().baseUrl(baseUrl).build();
            String raw = client.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "model", model,
                            "temperature", 0.0,
                            "messages", List.of(
                                    Map.of("role", "system", "content", systemPrompt),
                                    Map.of("role", "user", "content", "Tool data:\n" + context + "\n\nCustomer question: " + question)
                            )
                    ))
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(raw);
            String content = root.path("choices").path(0).path("message").path("content").asText();
            if (content == null || content.isBlank()) {
                return fallback.synthesizeAnswer(question, orderDetails, orderStatus, riderLocation, eta, delay);
            }
            return content.trim();
        } catch (Exception ex) {
            log.warn("External LLM provider '{}' failed, using deterministic grounded fallback: {}",
                    provider, ex.getMessage());
            return fallback.synthesizeAnswer(question, orderDetails, orderStatus, riderLocation, eta, delay);
        }
    }

    private boolean isExternalEnabled() {
        return !"deterministic".equalsIgnoreCase(provider)
                && baseUrl != null && !baseUrl.isBlank()
                && apiKey != null && !apiKey.isBlank();
    }
}
