package com.cloudvault.billing;

import com.cloudvault.billing.BillingService.*;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.PageResponse;
import com.cloudvault.security.AuthUser;
import com.cloudvault.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class BillingController {
    private final BillingService billing;
    private final ObjectProvider<MockGateway> mockGateway;

    public record CheckoutRequest(@NotBlank String planCode) {}

    public record SimulateRequest(@NotBlank String outcome) {}

    @GetMapping("/plans")
    public List<PlanDto> plans() {
        return billing.activePlans();
    }

    @GetMapping("/subscriptions/current")
    public Map<String, Object> current() {
        return billing.current(CurrentUser.get());
    }

    @PostMapping("/subscriptions/checkout")
    public Map<String, Object> checkout(@Valid @RequestBody CheckoutRequest req,
                                        @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return billing.checkout(CurrentUser.get(), req.planCode(), key);
    }

    @PostMapping("/subscriptions/cancel")
    public void cancel() {
        billing.cancel(CurrentUser.get(), true);
    }

    @PostMapping("/subscriptions/resume")
    public void resume() {
        billing.cancel(CurrentUser.get(), false);
    }

    @GetMapping("/payments")
    public PageResponse<PaymentDto> payments(@RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return billing.history(CurrentUser.get().tenantId(), page, size);
    }

    @GetMapping("/payments/{id}/invoice")
    public Map<String, Object> invoice(@PathVariable UUID id) {
        return billing.invoice(CurrentUser.get(), id);
    }

    @PostMapping("/payments/webhooks/{gateway}")
    public Map<String, String> webhook(@PathVariable String gateway, @RequestBody String body, HttpServletRequest req) {
        Map<String, String> headers = new HashMap<>();
        Collections.list(req.getHeaderNames()).forEach(h -> headers.put(h.toLowerCase(Locale.ROOT), req.getHeader(h)));
        billing.handleWebhook(gateway, body, headers);
        return Map.of("status", "ok");
    }

    @GetMapping("/payments/mock/{paymentId}")
    public Map<String, Object> mockInfo(@PathVariable UUID paymentId) {
        requireMock();
        return billing.mockPaymentInfo(CurrentUser.get(), paymentId);
    }

    /** Dev-only: simulates the gateway delivering a signed webhook for a test checkout. */
    @PostMapping("/payments/mock/{paymentId}/simulate")
    public Map<String, String> simulate(@PathVariable UUID paymentId, @Valid @RequestBody SimulateRequest req) {
        MockGateway mock = requireMock();
        AuthUser u = CurrentUser.get();
        String body = billing.buildMockEvent(u, paymentId, "success".equals(req.outcome()));
        billing.handleWebhook("mock", body, Map.of("x-mock-signature", mock.sign(body)));
        return Map.of("status", "delivered");
    }

    private MockGateway requireMock() {
        MockGateway m = mockGateway.getIfAvailable();
        if (m == null) throw ApiException.notFound("Mock gateway");
        return m;
    }
}
