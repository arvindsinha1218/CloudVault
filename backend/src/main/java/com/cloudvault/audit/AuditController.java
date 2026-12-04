package com.cloudvault.audit;

import com.cloudvault.billing.EntitlementService;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.PageResponse;
import com.cloudvault.domain.AuditLog;
import com.cloudvault.domain.User;
import com.cloudvault.repo.AuditRepository;
import com.cloudvault.repo.UserRepository;
import com.cloudvault.security.AuthUser;
import com.cloudvault.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
public class AuditController {
    private final AuditRepository repo;
    private final UserRepository users;
    private final EntitlementService entitlements;

    @GetMapping
    public PageResponse<Map<String, Object>> list(@RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "50") int size,
                                                  @RequestParam(required = false) String action) {
        AuthUser u = CurrentUser.requireTenantAdmin();
        String level = entitlements.currentPlan(u.tenantId()).getAuditLogs();
        if ("NONE".equals(level)) {
            throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "PLAN_FEATURE_UNAVAILABLE", "Audit logs need a paid plan");
        }
        PageRequest pr = PageRequest.of(page, Math.min(size, 200));
        // Filtering by action category is an "Advanced" audit feature (business plans).
        Page<AuditLog> p = action != null && !action.isBlank() && "ADVANCED".equals(level)
                ? repo.findByTenantIdAndActionStartingWithOrderByCreatedAtDesc(u.tenantId(), action.toUpperCase(), pr)
                : repo.findByTenantIdOrderByCreatedAtDesc(u.tenantId(), pr);
        Map<UUID, String> names = new HashMap<>();
        return PageResponse.of(p, a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("action", a.getAction());
            m.put("resourceType", a.getResourceType());
            m.put("resourceId", a.getResourceId());
            m.put("detail", a.getDetail());
            m.put("ipAddress", a.getIpAddress());
            m.put("createdAt", a.getCreatedAt());
            m.put("actor", a.getActorId() == null ? (a.getAction().startsWith("SHARE_LINK_") ? "Public link visitor" : "System")
                    : names.computeIfAbsent(a.getActorId(), id -> users.findById(id).map(User::getEmail).orElse("deleted user")));
            return m;
        });
    }
}
