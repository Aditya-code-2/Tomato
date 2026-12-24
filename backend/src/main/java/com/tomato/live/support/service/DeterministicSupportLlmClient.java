package com.tomato.live.support.service;

import com.tomato.live.common.util.OrderCodeUtil;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;

/**
 * Intent-aware, zero-hallucination answer synthesizer grounded strictly in read-only tool outputs.
 * Used when LLM_PROVIDER=deterministic and as an automatic fallback if external LLMs fail.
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
        String q = (question == null ? "" : question).toLowerCase(Locale.ROOT).trim();
        String status = String.valueOf(orderStatus.get("status"));
        String paymentStatus = String.valueOf(orderStatus.get("payment_status"));
        String restName = String.valueOf(orderDetails.get("restaurant_name"));
        String rawOrderId = String.valueOf(orderDetails.get("order_id"));
        String orderCode = OrderCodeUtil.toShortCode(rawOrderId);
        Object total = orderDetails.get("total_amount");
        Object etaMin = eta.get("eta_minutes");
        String etaStatus = String.valueOf(eta.get("eta_status"));
        boolean riderAssigned = Boolean.TRUE.equals(orderStatus.get("rider_assigned"));
        String riderName = String.valueOf(orderStatus.get("rider_name"));
        boolean locAvailable = Boolean.TRUE.equals(riderLocation.get("available"));

        boolean asksDelay = q.contains("late") || q.contains("delay") || q.contains("slow") || q.contains("why");
        boolean asksEta = q.contains("when") || q.contains("eta") || q.contains("arrive") || q.contains("time") || q.contains("long");
        boolean asksWhere = q.contains("where") || q.contains("location") || q.contains("track") || q.contains("rider") || q.contains("map");
        boolean asksPayment = q.contains("pay") || q.contains("bill") || q.contains("price") || q.contains("total") || q.contains("amount") || q.contains("paid");
        boolean asksCancel = q.contains("cancel") || q.contains("refund");
        boolean asksGreeting = q.matches("^(hi|hello|hey|namaste|hlo|help)\\b.*");

        StringBuilder sb = new StringBuilder();

        if (asksGreeting && !asksDelay && !asksEta && !asksWhere && !asksPayment && !asksCancel) {
            sb.append("Hi! I'm tracking your order #").append(orderCode)
                    .append(" from ").append(restName)
                    .append(". It is currently ").append(humanStatus(status)).append(".");
            appendQuickEta(sb, status, etaMin, etaStatus);
            sb.append(" You can ask me about live location, arrival time, delays, payment, or cancellation.");
            return sb.toString();
        }

        if (asksCancel) {
            if ("PLACED".equals(status)) {
                sb.append("Order #").append(orderCode).append(" is still PLACED, so you can cancel it directly using the Cancel button on your tracking card.");
            } else if ("CANCELLED".equals(status)) {
                sb.append("Order #").append(orderCode).append(" is already cancelled.");
            } else if ("DELIVERED".equals(status)) {
                sb.append("Order #").append(orderCode).append(" has already been delivered and cannot be cancelled.");
            } else {
                sb.append("Order #").append(orderCode).append(" is currently ").append(humanStatus(status))
                        .append(". Self-service cancellation is only allowed while an order is PLACED. Please contact support for urgent help.");
            }
            return sb.toString();
        }

        if (asksPayment) {
            sb.append("Order #").append(orderCode).append(" from ").append(restName)
                    .append(" has a total of ₹").append(total)
                    .append(". Payment status is ").append(paymentStatus).append(".");
            if ("PENDING".equals(paymentStatus) && "PLACED".equals(status)) {
                sb.append(" Please complete payment so the kitchen can accept and start preparing your order.");
            }
            return sb.toString();
        }

        if (asksDelay) {
            sb.append("Order #").append(orderCode).append(" is currently ").append(humanStatus(status)).append(". ");
            if (delay != null && delay.category() != null && !"NONE".equals(delay.category().name())) {
                sb.append("Detected issue: ").append(delay.category().name())
                        .append(" — ").append(delay.reason());
            } else if ("PLACED".equals(status) && "PENDING".equals(paymentStatus)) {
                sb.append("Your order is waiting for payment confirmation before the kitchen can start cooking.");
            } else {
                sb.append("Good news — no unusual delay is detected right now.");
            }
            appendQuickEta(sb, status, etaMin, etaStatus);
            return sb.toString();
        }

        if (asksEta) {
            sb.append("Order #").append(orderCode).append(" (").append(restName).append(") is ")
                    .append(humanStatus(status)).append(".");
            appendQuickEta(sb, status, etaMin, etaStatus);
            if (riderAssigned && !locAvailable && !"DELIVERED".equals(status)) {
                sb.append(" Your rider's live GPS ping is temporarily unavailable, so ETA will update once their next ping arrives.");
            }
            return sb.toString();
        }

        if (asksWhere) {
            sb.append("Order #").append(orderCode).append(" from ").append(restName)
                    .append(" is ").append(humanStatus(status)).append(".");
            if (riderAssigned) {
                sb.append(" Your rider is ").append(riderName).append(".");
                if (locAvailable) {
                    sb.append(" Live GPS is active on your map — follow the red route line for real-time movement.");
                } else {
                    sb.append(" Live GPS is currently unavailable or older than 60 seconds.");
                }
            } else if (!"DELIVERED".equals(status) && !"CANCELLED".equals(status)) {
                sb.append(" A rider hasn't been assigned yet; dispatch starts automatically when the kitchen marks your order READY.");
            }
            appendQuickEta(sb, status, etaMin, etaStatus);
            return sb.toString();
        }

        // Default status summary
        sb.append("Order #").append(orderCode).append(" from ").append(restName)
                .append(" is currently ").append(humanStatus(status)).append(".");
        if ("PENDING".equals(paymentStatus) && "PLACED".equals(status)) {
            sb.append(" Payment is still pending (₹").append(total).append(").");
        } else if (riderAssigned) {
            sb.append(" Rider: ").append(riderName)
                    .append(locAvailable ? " (live GPS active)." : " (GPS temporarily unavailable).");
        } else if (!"DELIVERED".equals(status) && !"CANCELLED".equals(status)) {
            sb.append(" Waiting for kitchen/rider assignment.");
        }
        appendQuickEta(sb, status, etaMin, etaStatus);
        if (delay != null && delay.category() != null && !"NONE".equals(delay.category().name())) {
            sb.append(" Note: ").append(delay.reason());
        }
        return sb.toString();
    }

    private void appendQuickEta(StringBuilder sb, String status, Object etaMin, String etaStatus) {
        if ("DELIVERED".equals(status)) {
            sb.append(" Enjoy your meal!");
        } else if ("CANCELLED".equals(status)) {
            sb.append(" This order was cancelled.");
        } else if (etaMin != null) {
            sb.append(" Estimated arrival: ~").append(etaMin).append(" min.");
        } else if (etaStatus != null && !"null".equals(etaStatus)) {
            sb.append(" ETA is currently pending (").append(etaStatus.replace('_', ' ').toLowerCase(Locale.ROOT)).append(").");
        }
    }

    private String humanStatus(String status) {
        return switch (status) {
            case "PLACED" -> "PLACED (waiting for confirmation)";
            case "ACCEPTED" -> "being PREPARED by the kitchen";
            case "READY" -> "READY for rider pickup";
            case "PICKED_UP" -> "OUT FOR DELIVERY";
            case "DELIVERED" -> "DELIVERED";
            case "CANCELLED" -> "CANCELLED";
            default -> status;
        };
    }
}
