package com.cloudvault.billing;

import com.cloudvault.audit.AuditService;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.AppProperties;
import com.cloudvault.common.Crypto;
import com.cloudvault.common.PageResponse;
import com.cloudvault.domain.*;
import com.cloudvault.notification.NotificationService;
import com.cloudvault.repo.*;
import com.cloudvault.security.AuthUser;
import com.cloudvault.storage.QuotaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Subscription lifecycle (blueprint §10). Plans are activated only from verified, idempotently-processed
 * gateway webhooks — never from browser redirects.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {
    private final PlanRepository plans;
    private final SubscriptionRepository subscriptions;
    private final SubscriptionEventRepository events;
    private final PaymentRepository payments;
    private final WebhookEventRepository webhookEvents;
    private final MemberRepository members;
    private final TenantRepository tenants;
    private final UserRepository users;
    private final EntitlementService entitlements;
    private final QuotaService quota;
    private final PaymentGateway gateway;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AppProperties props;

    public record PlanDto(String code, String name, String audience, long pricePaise, String billingPeriod,
                          long storageLimitBytes, int maxUsers, long maxFileBytes, int maxShareLinks, boolean passwordLinks,
                          int versionDays, int trashDays, boolean teamFolders, String auditLogs, boolean prioritySupport,
                          long monthlyDownloadBytes, boolean customPricing) {
        static PlanDto of(Plan p) {
            return new PlanDto(p.getCode(), p.getName(), p.getAudience(), p.getPricePaise(), p.getBillingPeriod(),
                    p.getStorageLimitBytes(), p.getMaxUsers(), p.getMaxFileBytes(), p.getMaxShareLinks(), p.isPasswordLinks(),
                    p.getVersionDays(), p.getTrashDays(), p.isTeamFolders(), p.getAuditLogs(), p.isPrioritySupport(),
                    p.getMonthlyDownloadBytes(), p.isCustomPricing());
        }
    }

    public record SubscriptionDto(UUID id, String status, PlanDto plan, Instant startedAt, Instant currentPeriodEnd,
                                  Instant graceUntil, boolean cancelAtPeriodEnd, String gateway) {}

    public record PaymentDto(UUID id, String planCode, String planName, long amountPaise, String currency, String status,
                             String gateway, String gatewayOrderId, String invoiceNumber, Instant createdAt, Instant paidAt) {}

    public List<PlanDto> activePlans() {
        return plans.findByActiveTrueOrderBySortOrderAsc().stream().map(PlanDto::of).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> current(AuthUser user) {
        Subscription s = entitlements.currentSubscription(user.tenantId()).orElse(null);
        Plan p = entitlements.currentPlan(user.tenantId());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("subscription", s == null ? null : new SubscriptionDto(s.getId(), s.getStatus(), PlanDto.of(p),
                s.getStartedAt(), s.getCurrentPeriodEnd(), s.getGraceUntil(), s.isCancelAtPeriodEnd(), s.getGateway()));
        out.put("plan", PlanDto.of(p));
        out.put("members", members.countByTenantIdAndStatus(user.tenantId(), "ACTIVE"));
        out.put("gateway", gateway.name());
        return out;
    }

    /** Starts checkout for a paid plan, or schedules a move to Free at period end. Idempotent per key. */
    @Transactional
    public Map<String, Object> checkout(AuthUser user, String planCode, String idempotencyKey) {
        if (!user.isTenantAdmin()) throw ApiException.forbidden("Only the workspace owner or an admin can change the plan");
        Plan target = plans.findByCode(planCode).filter(Plan::isActive)
                .orElseThrow(() -> ApiException.badRequest("PLAN_NOT_FOUND", "Unknown plan"));
        if (target.isCustomPricing()) {
            throw ApiException.badRequest("CONTACT_SALES", "Enterprise pricing is custom. Contact sales for a quote.");
        }
        Tenant tenant = tenants.findById(user.tenantId()).orElseThrow();
        if ("BUSINESS".equals(target.getAudience()) && !"BUSINESS".equals(tenant.getTenantType())) {
            throw ApiException.badRequest("PLAN_AUDIENCE_MISMATCH", "Business plans are for business workspaces. Create a business workspace first.");
        }
        Subscription current = entitlements.currentSubscription(user.tenantId()).orElse(null);
        Plan currentPlan = entitlements.currentPlan(user.tenantId());
        ensureFits(user.tenantId(), target);

        if (target.isFree()) {
            if (current == null || currentPlan.isFree()) throw ApiException.badRequest("ALREADY_ON_PLAN", "You're already on the Free plan");
            String from = current.getStatus();
            current.setCancelAtPeriodEnd(true);
            event(current, from, from, "Downgrade to Free scheduled at period end");
            audit.record(user.tenantId(), user.userId(), "SUBSCRIPTION_DOWNGRADE_SCHEDULED", "SUBSCRIPTION", current.getId(), "FREE");
            return Map.of("scheduled", true, "effectiveAt", String.valueOf(current.getCurrentPeriodEnd()));
        }
        boolean renewal = current != null && current.getPlanId().equals(target.getId());
        if (renewal && "ACTIVE".equals(current.getStatus()) && !current.isCancelAtPeriodEnd()) {
            throw ApiException.badRequest("ALREADY_ON_PLAN", "You're already on this plan");
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<Payment> existing = payments.findByTenantIdAndIdempotencyKey(user.tenantId(), idempotencyKey);
            if (existing.isPresent()) return checkoutResponse(existing.get(), target);
        }
        Payment p = new Payment();
        p.setTenantId(user.tenantId());
        p.setPlanId(target.getId());
        p.setGateway(gateway.name());
        p.setAmountPaise(target.getPricePaise());
        p.setStatus("PENDING");
        p.setIdempotencyKey(idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey);
        p.setGatewayOrderId(gateway.createOrder(p));
        payments.save(p);
        audit.record(user.tenantId(), user.userId(), "CHECKOUT_CREATED", "PAYMENT", p.getId(), target.getCode());
        return checkoutResponse(p, target);
    }

    private Map<String, Object> checkoutResponse(Payment p, Plan plan) {
        Map<String, Object> out = new LinkedHashMap<>(gateway.checkoutParams(p));
        out.put("paymentId", p.getId());
        out.put("status", p.getStatus());
        out.put("planCode", plan.getCode());
        out.put("planName", plan.getName());
        out.put("amountPaise", p.getAmountPaise());
        return out;
    }

    /** Downgrade guard: never delete files automatically — block the change instead. */
    private void ensureFits(UUID tenantId, Plan target) {
        QuotaService.Usage u = quota.usage(tenantId);
        long memberCount = members.countByTenantIdAndStatus(tenantId, "ACTIVE");
        if (u.usedBytes() + u.reservedBytes() > target.getStorageLimitBytes()) {
            throw new ApiException(HttpStatus.CONFLICT, "DOWNGRADE_BLOCKED_STORAGE",
                    "You're using more storage than the " + target.getName() + " plan includes. Delete files first.",
                    Map.of("usedBytes", u.usedBytes(), "planBytes", target.getStorageLimitBytes()));
        }
        if (memberCount > target.getMaxUsers()) {
            throw new ApiException(HttpStatus.CONFLICT, "DOWNGRADE_BLOCKED_MEMBERS",
                    "Your workspace has " + memberCount + " members; " + target.getName() + " allows " + target.getMaxUsers() + ".",
                    Map.of("members", memberCount, "maxUsers", target.getMaxUsers()));
        }
    }

    @Transactional
    public void cancel(AuthUser user, boolean cancel) {
        if (!user.isTenantAdmin()) throw ApiException.forbidden("Only the workspace owner or an admin can manage billing");
        Subscription s = entitlements.currentSubscription(user.tenantId())
                .orElseThrow(() -> ApiException.notFound("Subscription"));
        if (entitlements.currentPlan(user.tenantId()).isFree()) throw ApiException.badRequest("FREE_PLAN", "The Free plan has nothing to cancel");
        s.setCancelAtPeriodEnd(cancel);
        event(s, s.getStatus(), s.getStatus(), cancel ? "Cancellation requested (access continues until period end)" : "Cancellation withdrawn");
        audit.record(user.tenantId(), user.userId(), cancel ? "SUBSCRIPTION_CANCELLED" : "SUBSCRIPTION_RESUMED", "SUBSCRIPTION", s.getId(), null);
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentDto> history(UUID tenantId, int page, int size) {
        Map<UUID, Plan> planMap = new HashMap<>();
        plans.findAll().forEach(p -> planMap.put(p.getId(), p));
        return PageResponse.of(payments.findByTenantIdOrderByCreatedAtDesc(tenantId, PageRequest.of(page, Math.min(size, 100))),
                p -> toDto(p, planMap.get(p.getPlanId())));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> invoice(AuthUser user, UUID paymentId) {
        Payment p = payments.findById(paymentId).filter(x -> x.getTenantId().equals(user.tenantId()) && "PAID".equals(x.getStatus()))
                .orElseThrow(() -> ApiException.notFound("Invoice"));
        Plan plan = plans.findById(p.getPlanId()).orElseThrow();
        Tenant t = tenants.findById(p.getTenantId()).orElseThrow();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("invoiceNumber", p.getInvoiceNumber());
        out.put("issuedAt", p.getPaidAt());
        out.put("billedTo", t.getName());
        out.put("description", "CloudVault " + plan.getName() + " — 1 month");
        out.put("amountPaise", p.getAmountPaise());
        out.put("currency", p.getCurrency());
        out.put("gateway", p.getGateway());
        out.put("gatewayPaymentId", p.getGatewayPaymentId());
        out.put("note", "Prices exclude GST where applicable. This is a payment receipt, not a GST tax invoice.");
        return out;
    }

    public PaymentDto toDto(Payment p, Plan plan) {
        return new PaymentDto(p.getId(), plan == null ? null : plan.getCode(), plan == null ? null : plan.getName(),
                p.getAmountPaise(), p.getCurrency(), p.getStatus(), p.getGateway(), p.getGatewayOrderId(),
                p.getInvoiceNumber(), p.getCreatedAt(), p.getPaidAt());
    }

    // ------------------------------------------------------------------ webhooks

    /** Verified, idempotent, out-of-order tolerant webhook processing. */
    @Transactional
    public void handleWebhook(String gatewayName, String rawBody, Map<String, String> headers) {
        if (!gateway.name().equals(gatewayName)) throw ApiException.notFound("Gateway");
        PaymentGateway.GatewayEvent e = gateway.verify(rawBody, headers)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "SIGNATURE_INVALID", "Invalid webhook signature"));
        if (webhookEvents.existsByGatewayAndEventId(gatewayName, e.eventId())) {
            log.info("Duplicate webhook {} ignored", e.eventId());
            return;
        }
        WebhookEvent stored = new WebhookEvent();
        stored.setGateway(gatewayName);
        stored.setEventId(e.eventId());
        stored.setEventType(e.type());
        stored.setPayload(rawBody);
        webhookEvents.save(stored);

        Optional<Payment> maybe = payments.findByGatewayOrderId(e.orderId());
        if (maybe.isEmpty()) {
            log.warn("Webhook {} for unknown order {}", e.eventId(), e.orderId());
            return;
        }
        Payment p = maybe.get();
        if (e.captured()) {
            if ("PAID".equals(p.getStatus())) return;     // already applied (duplicate or out-of-order)
            p.setStatus("PAID");
            p.setPaidAt(Instant.now());
            p.setGatewayPaymentId(e.paymentId());
            p.setInvoiceNumber("CV-" + DateTimeFormatter.ofPattern("yyyyMMdd").format(ZonedDateTime.now(ZoneOffset.UTC))
                    + "-" + p.getId().toString().substring(0, 8).toUpperCase());
            activate(p);
        } else if (e.failed()) {
            if ("PAID".equals(p.getStatus())) return;     // a late failure never downgrades a captured payment
            p.setStatus("FAILED");
            notifyOwners(p.getTenantId(), "Payment failed", "Your CloudVault payment didn't go through. Please try again from Billing.");
        }
        stored.setProcessed(true);
    }

    private void activate(Payment p) {
        Plan plan = plans.findById(p.getPlanId()).orElseThrow();
        Subscription current = entitlements.currentSubscription(p.getTenantId()).orElse(null);
        Subscription target;
        if (current != null && current.getPlanId().equals(plan.getId())) {
            // Renewal / recovery: extend from the later of now or the current period end.
            target = current;
            Instant base = current.getCurrentPeriodEnd() != null && current.getCurrentPeriodEnd().isAfter(Instant.now())
                    ? current.getCurrentPeriodEnd() : Instant.now();
            String from = target.getStatus();
            target.setCurrentPeriodEnd(ZonedDateTime.ofInstant(base, ZoneOffset.UTC).plusMonths(1).toInstant());
            target.setStatus("ACTIVE");
            target.setGraceUntil(null);
            target.setCancelAtPeriodEnd(false);
            event(target, from, "ACTIVE", "Renewed via payment " + p.getId());
        } else {
            if (current != null) {
                String from = current.getStatus();
                current.setStatus("ENDED");
                event(current, from, "ENDED", "Replaced by " + plan.getCode());
            }
            target = new Subscription();
            target.setTenantId(p.getTenantId());
            target.setPlanId(plan.getId());
            target.setStatus("ACTIVE");
            target.setGateway(p.getGateway());
            target.setCurrentPeriodEnd(ZonedDateTime.now(ZoneOffset.UTC).plusMonths(1).toInstant());
            subscriptions.save(target);
            event(target, null, "ACTIVE", "Activated " + plan.getCode() + " via payment " + p.getId());
        }
        p.setSubscriptionId(target.getId());
        audit.record(p.getTenantId(), null, "SUBSCRIPTION_ACTIVATED", "SUBSCRIPTION", target.getId(), plan.getCode());
        notifyOwners(p.getTenantId(), "Payment received — " + plan.getName() + " is active",
                "Thanks! Invoice " + p.getInvoiceNumber() + ". Your plan renews on " + target.getCurrentPeriodEnd() + ".");
    }

    // ------------------------------------------------------------------ lifecycle (worker)

    @Transactional
    public void runLifecycle() {
        Instant now = Instant.now();
        for (Subscription s : subscriptions.findByStatusAndCurrentPeriodEndBefore("ACTIVE", now)) {
            if (s.isCancelAtPeriodEnd()) {
                s.setStatus("EXPIRED");
                event(s, "ACTIVE", "EXPIRED", "Period ended after cancellation");
                Subscription free = entitlements.startFreeSubscription(s.getTenantId());
                event(free, null, "ACTIVE", "Moved to Free");
                notifyOwners(s.getTenantId(), "Your plan has ended", "Your workspace is now on the Free plan. Your files are safe; "
                        + "uploads are paused if you're over the Free storage limit.");
            } else {
                s.setStatus("GRACE_PERIOD");
                s.setGraceUntil(now.plusSeconds(props.billing().graceDays() * 86400L));
                event(s, "ACTIVE", "GRACE_PERIOD", "Renewal payment not received");
                notifyOwners(s.getTenantId(), "Action needed: renew your CloudVault plan",
                        "We couldn't renew your plan. Pay within " + props.billing().graceDays()
                                + " days from Billing to avoid paused uploads.");
            }
        }
        for (Subscription s : subscriptions.findByStatusAndGraceUntilBefore("GRACE_PERIOD", now)) {
            s.setStatus("RESTRICTED");
            event(s, "GRACE_PERIOD", "RESTRICTED", "Grace period expired");
            notifyOwners(s.getTenantId(), "Uploads paused", "Your grace period ended. Uploads are paused; downloads and "
                    + "deletion still work. Renew from Billing to restore full access.");
        }
    }

    private void event(Subscription s, String from, String to, String note) {
        SubscriptionEvent e = new SubscriptionEvent();
        e.setTenantId(s.getTenantId());
        e.setSubscriptionId(s.getId());
        e.setFromStatus(from);
        e.setToStatus(to);
        e.setNote(note);
        events.save(e);
    }

    private void notifyOwners(UUID tenantId, String subject, String body) {
        members.findByTenantIdAndStatus(tenantId, "ACTIVE").stream().filter(TenantMember::isAdmin)
                .forEach(m -> users.findById(m.getUserId()).ifPresent(u -> notifications.notify(u, "billing", subject, body)));
    }

    // ------------------------------------------------------------------ mock checkout (dev only)

    @Transactional
    public Map<String, Object> mockPaymentInfo(AuthUser user, UUID paymentId) {
        Payment p = payments.findById(paymentId).filter(x -> x.getTenantId().equals(user.tenantId()))
                .orElseThrow(() -> ApiException.notFound("Payment"));
        return checkoutResponse(p, plans.findById(p.getPlanId()).orElseThrow());
    }

    public String buildMockEvent(AuthUser user, UUID paymentId, boolean success) {
        Payment p = payments.findById(paymentId).filter(x -> x.getTenantId().equals(user.tenantId()))
                .orElseThrow(() -> ApiException.notFound("Payment"));
        return "{\"id\":\"evt_" + Crypto.randomToken(12) + "\",\"event\":\"" + (success ? "payment.captured" : "payment.failed")
                + "\",\"payload\":{\"order_id\":\"" + p.getGatewayOrderId() + "\",\"payment_id\":\"pay_mock_" + Crypto.randomToken(8) + "\"}}";
    }
}
