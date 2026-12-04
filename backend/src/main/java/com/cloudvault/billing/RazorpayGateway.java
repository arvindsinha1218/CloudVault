package com.cloudvault.billing;

import com.cloudvault.common.AppProperties;
import com.cloudvault.common.Crypto;
import com.cloudvault.domain.Payment;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * Razorpay Orders + Checkout + webhooks (payment.captured / order.paid / payment.failed).
 * Each billing period is paid as an order; migrate to Razorpay Subscriptions for automatic mandates.
 */
@Component
@ConditionalOnProperty(name = "cloudvault.billing.gateway", havingValue = "razorpay")
public class RazorpayGateway implements PaymentGateway {
    private final AppProperties.Billing.Razorpay cfg;
    private final ObjectMapper mapper;
    private final RestClient http;

    public RazorpayGateway(AppProperties props, ObjectMapper mapper) {
        this.cfg = props.billing().razorpay();
        this.mapper = mapper;
        if (cfg.keyId().isBlank() || cfg.keySecret().isBlank() || cfg.webhookSecret().isBlank()) {
            throw new IllegalStateException("RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET and RAZORPAY_WEBHOOK_SECRET are required");
        }
        String basic = Base64.getEncoder().encodeToString((cfg.keyId() + ":" + cfg.keySecret()).getBytes(StandardCharsets.UTF_8));
        this.http = RestClient.builder().baseUrl("https://api.razorpay.com/v1")
                .defaultHeader("Authorization", "Basic " + basic).build();
    }

    @Override
    public String name() {
        return "razorpay";
    }

    @Override
    public String createOrder(Payment payment) {
        JsonNode res = http.post().uri("/orders").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", payment.getAmountPaise(), "currency", payment.getCurrency(),
                        "receipt", payment.getId().toString().substring(0, 30),
                        "notes", Map.of("tenant_id", payment.getTenantId().toString())))
                .retrieve().body(JsonNode.class);
        return res.path("id").asText();
    }

    @Override
    public Map<String, Object> checkoutParams(Payment payment) {
        return Map.of("gateway", "razorpay", "keyId", cfg.keyId(), "orderId", payment.getGatewayOrderId(),
                "amount", payment.getAmountPaise(), "currency", payment.getCurrency());
    }

    @Override
    public Optional<GatewayEvent> verify(String rawBody, Map<String, String> headers) {
        String sig = headers.get("x-razorpay-signature");
        if (!Crypto.constantTimeEquals(Crypto.hmacSha256Hex(cfg.webhookSecret(), rawBody), sig)) return Optional.empty();
        try {
            JsonNode n = mapper.readTree(rawBody);
            String eventId = headers.getOrDefault("x-razorpay-event-id", Crypto.sha256Hex(rawBody));
            JsonNode payment = n.path("payload").path("payment").path("entity");
            String orderId = payment.path("order_id").asText(n.path("payload").path("order").path("entity").path("id").asText());
            return Optional.of(new GatewayEvent(eventId, n.path("event").asText(), orderId, payment.path("id").asText(null)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
