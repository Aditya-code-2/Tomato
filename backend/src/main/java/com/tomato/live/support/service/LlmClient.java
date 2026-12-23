package com.tomato.live.support.service;

import java.util.Map;

/**
 * Provider-independent LLM abstraction for grounded customer support replies.
 */
public interface LlmClient {

    String providerName();

    String synthesizeAnswer(String question,
                            Map<String, Object> orderDetails,
                            Map<String, Object> orderStatus,
                            Map<String, Object> riderLocation,
                            Map<String, Object> eta,
                            DelayClassifier.DelayClassification delay);
}
