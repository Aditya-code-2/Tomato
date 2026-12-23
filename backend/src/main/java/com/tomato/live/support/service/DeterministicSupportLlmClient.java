package com.tomato.live.support.service;

import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Zero-hallucination deterministic answer synthesizer grounded strictly in tool outputs.
 * Used when LLM_PROVIDER=deterministic and as an automatic outage fallback for external LLMs.
 */
@Component
public class DeterministicSupportLlmClient implements LlmClient {

    @Override
    public String providerName() {
        return "deterministic";
    }

    @Override
    public String synthesizeAnswer(String question,
                                   Map<String, Object> orderDetails,
                                   Map<String, Object> orderStatus,
                                   Map<String, Object> riderLocation,
                                   Map<String, Object> eta,
                                   DelayClassifier.DelayClassification delay) {
        String status = String.valueOf(orderStatus.get("status"));
        String restName = String.valueOf(orderDetails.get("restaurant_name"));
        String orderId = String.valueOf(orderDetails.get("order_id"));
        Object etaMin = eta.get("eta_minutes");
        String etaStatus = String.valueOf(eta.get("eta_status"));
        boolean locAvailable = Boolean.TRUE.equals(riderLocation.get("available"));

        StringBuilder sb = new StringBuilder();
        sb.append("Order ").append(orderId).append(" from ").append(restName)
                .append(" is currently ").append(status).append(".");

        if (Boolean.TRUE.equals(orderStatus.get("rider_assigned"))) {
            sb.append(" Assigned rider: ").append(orderStatus.get("rider_name")).append(".");
            if (locAvailable) {
                sb.append(" Live location: (")
                        .append(riderLocation.get("lat")).append(", ")
                        .append(riderLocation.get("lng")).append(").");
            } else {
                sb.append(" Live rider GPS location is currently unavailable or stale.");
            }
        } else if (!"DELIVERED".equals(status) && !"CANCELLED".equals(status)) {
            sb.append(" No rider has been assigned yet.");
        }

        if (etaMin != null && !"DELIVERED".equals(status)) {
            sb.append(" Estimated arrival: ~").append(etaMin).append(" minute(s) (").append(etaStatus).append(").");
        } else if ("DELIVERED".equals(status)) {
            sb.append(" Your order has been delivered.");
        } else if (!"CANCELLED".equals(status)) {
            sb.append(" ETA is currently unavailable (").append(etaStatus).append(").");
        }

        if (delay != null && delay.category().name() != null && !"NONE".equals(delay.category().name())) {
            sb.append(" Delay classification: ").append(delay.category().name())
                    .append(" — ").append(delay.reason());
        }
        return sb.toString();
    }
}
