package com.cloudvault.billing;

import com.cloudvault.common.AppProperties;
import com.cloudvault.common.Crypto;
import com.cloudvault.domain.Payment;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Development gateway. Checkout happens on a CloudVault test page; the "payment" is delivered as an
 * HMAC-signed webhook through the same verification and idempotency path as a real gateway.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "cloudvault.billing.gateway", havingValue = "mock", matchIfMissing = true)
public class MockGateway implements PaymentGateway {
    private final AppProperties props;
    private final ObjectMapper mapper;

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public String createOrder(Payment payment) {
        return "mock_order_" + Crypto.randomToken(12);
    }

    @Override
    public Map<String, Object> checkoutParams(Payment payment) {
        return Map.of("gateway", "mock", "orderId", payment.getGatewayOrderId(),
                "checkoutPath", "/billing/checkout/" + payment.getId());
    }

    public String sign(String body) {
        return Crypto.hmacSha256Hex(props.billing().mockWebhookSecret(), body);
    }

    @Override
    public Optional<GatewayEvent> verify(String rawBody, Map<String, String> headers) {
        String sig = headers.get("x-mock-signature");
        if (!Crypto.constantTimeEquals(sign(rawBody), sig)) return Optional.empty();
        try {
            JsonNode n = mapper.readTree(rawBody);
            return Optional.of(new GatewayEvent(n.path("id").asText(), n.path("event").asText(),
                    n.path("payload").path("order_id").asText(), n.path("payload").path("payment_id").asText(null)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
