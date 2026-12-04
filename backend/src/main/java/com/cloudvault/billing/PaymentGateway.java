package com.cloudvault.billing;

import com.cloudvault.domain.Payment;

import java.util.Map;
import java.util.Optional;

public interface PaymentGateway {
    /** Normalised gateway event after signature verification. */
    record GatewayEvent(String eventId, String type, String orderId, String paymentId) {
        public boolean captured() {
            return "payment.captured".equals(type) || "order.paid".equals(type);
        }

        public boolean failed() {
            return "payment.failed".equals(type);
        }
    }

    String name();

    /** Creates the order at the gateway; returns the gateway order id. */
    String createOrder(Payment payment);

    /** Data the browser needs to open checkout. Never includes secrets. */
    Map<String, Object> checkoutParams(Payment payment);

    /** Verifies the signature over the raw body and parses the event. Empty when the signature is invalid. */
    Optional<GatewayEvent> verify(String rawBody, Map<String, String> headers);
}
