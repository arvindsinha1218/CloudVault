package com.cloudvault.billing;

import com.cloudvault.domain.Plan;
import com.cloudvault.domain.Subscription;
import com.cloudvault.repo.PlanRepository;
import com.cloudvault.repo.SubscriptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Resolves the plan entitlements that apply to a tenant right now. */
@Service
@RequiredArgsConstructor
public class EntitlementService {
    public static final List<String> LIVE_STATUSES = List.of("ACTIVE", "GRACE_PERIOD", "RESTRICTED");

    private final SubscriptionRepository subscriptions;
    private final PlanRepository plans;

    public Optional<Subscription> currentSubscription(UUID tenantId) {
        return subscriptions.findFirstByTenantIdAndStatusInOrderByCreatedAtDesc(tenantId, LIVE_STATUSES);
    }

    public Plan currentPlan(UUID tenantId) {
        return currentSubscription(tenantId)
                .flatMap(s -> plans.findById(s.getPlanId()))
                .orElseGet(this::freePlan);
    }

    public Plan freePlan() {
        return plans.findByCode("FREE").orElseThrow();
    }

    /** Grace period expiry restricts new uploads; downloads and deletion stay available. */
    public boolean uploadsRestricted(UUID tenantId) {
        return currentSubscription(tenantId).map(s -> "RESTRICTED".equals(s.getStatus())).orElse(false);
    }

    public Subscription startFreeSubscription(UUID tenantId) {
        Subscription s = new Subscription();
        s.setTenantId(tenantId);
        s.setPlanId(freePlan().getId());
        s.setStatus("ACTIVE");
        return subscriptions.save(s);
    }
}
