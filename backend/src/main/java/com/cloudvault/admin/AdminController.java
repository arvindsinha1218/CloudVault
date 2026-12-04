package com.cloudvault.admin;

import com.cloudvault.audit.AuditService;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.PageResponse;
import com.cloudvault.domain.Plan;
import com.cloudvault.domain.SupportTicket;
import com.cloudvault.domain.Tenant;
import com.cloudvault.billing.BillingService;
import com.cloudvault.repo.*;
import com.cloudvault.security.AuthUser;
import com.cloudvault.security.CurrentUser;
import com.cloudvault.worker.WorkerJobs;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** Platform administration (customers, plans, payments, usage, support, alerts). Requires platform ADMIN role. */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {
    private final JdbcTemplate jdbc;
    private final TenantRepository tenants;
    private final PlanRepository plans;
    private final PaymentRepository payments;
    private final SupportTicketRepository tickets;
    private final BillingService billing;
    private final AuditService audit;
    private final ObjectProvider<WorkerJobs> worker;

    public record TenantStatusRequest(@Pattern(regexp = "ACTIVE|SUSPENDED") String status) {}

    public record PlanUpdate(@Min(0) Long pricePaise, Boolean active, @Min(1) Long storageLimitBytes, @Min(1) Integer maxUsers,
                             @Min(1) Long maxFileBytes, @Min(0) Integer maxShareLinks, @Min(1) Long monthlyDownloadBytes) {}

    @GetMapping("/customers")
    public Map<String, Object> customers(@RequestParam(defaultValue = "") String q,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "25") int size) {
        int limit = Math.min(size, 100);
        String like = "%" + q.toLowerCase(Locale.ROOT) + "%";
        String base = """
                FROM tenants t
                LEFT JOIN tenant_members om ON om.tenant_id = t.id AND om.role = 'OWNER'
                LEFT JOIN users o ON o.id = om.user_id
                LEFT JOIN storage_usage su ON su.tenant_id = t.id
                LEFT JOIN LATERAL (SELECT s.status, p.code, p.name FROM subscriptions s JOIN plans p ON p.id = s.plan_id
                                   WHERE s.tenant_id = t.id AND s.status IN ('ACTIVE','GRACE_PERIOD','RESTRICTED')
                                   ORDER BY s.created_at DESC LIMIT 1) sub ON true
                WHERE lower(t.name) LIKE ? OR lower(coalesce(o.email,'')) LIKE ?
                """;
        Long total = jdbc.queryForObject("SELECT COUNT(*) " + base, Long.class, like, like);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT t.id, t.name, t.tenant_type AS type, t.status, t.created_at AS "createdAt", o.email AS "ownerEmail",
                       COALESCE(su.used_bytes,0) AS "usedBytes", COALESCE(su.file_count,0) AS "fileCount",
                       sub.code AS "planCode", sub.name AS "planName", sub.status AS "subscriptionStatus",
                       (SELECT COUNT(*) FROM tenant_members m WHERE m.tenant_id = t.id AND m.status = 'ACTIVE') AS "members"
                """ + base + " ORDER BY t.created_at DESC LIMIT ? OFFSET ?", like, like, limit, page * limit);
        return Map.of("items", rows, "total", total == null ? 0 : total, "page", page, "size", limit);
    }

    @PatchMapping("/customers/{id}")
    @Transactional
    public Map<String, Object> setStatus(@PathVariable UUID id, @RequestBody TenantStatusRequest req) {
        AuthUser admin = CurrentUser.get();
        Tenant t = tenants.findById(id).orElseThrow(() -> ApiException.notFound("Customer"));
        if (t.getId().equals(admin.tenantId()) && "SUSPENDED".equals(req.status())) {
            throw ApiException.badRequest("SELF_SUSPEND", "You can't suspend your own workspace");
        }
        t.setStatus(req.status());
        audit.record(t.getId(), admin.userId(), "ADMIN_TENANT_" + req.status(), "TENANT", t.getId(), null);
        return Map.of("id", t.getId(), "status", t.getStatus());
    }

    @GetMapping("/analytics")
    public Map<String, Object> analytics() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tenants", jdbc.queryForObject("SELECT COUNT(*) FROM tenants", Long.class));
        out.put("businessTenants", jdbc.queryForObject("SELECT COUNT(*) FROM tenants WHERE tenant_type = 'BUSINESS'", Long.class));
        out.put("users", jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class));
        out.put("files", jdbc.queryForObject("SELECT COUNT(*) FROM files WHERE status = 'ACTIVE'", Long.class));
        out.put("storageUsedBytes", jdbc.queryForObject("SELECT COALESCE(SUM(used_bytes),0) FROM storage_usage", Long.class));
        out.put("storageReservedBytes", jdbc.queryForObject("SELECT COALESCE(SUM(reserved_bytes),0) FROM storage_usage", Long.class));
        out.put("paidSubscriptions", jdbc.queryForObject("SELECT COUNT(*) FROM subscriptions s JOIN plans p ON p.id = s.plan_id "
                + "WHERE s.status IN ('ACTIVE','GRACE_PERIOD') AND p.price_paise > 0", Long.class));
        out.put("mrrPaise", jdbc.queryForObject("SELECT COALESCE(SUM(p.price_paise),0) FROM subscriptions s JOIN plans p ON p.id = s.plan_id "
                + "WHERE s.status = 'ACTIVE' AND NOT s.cancel_at_period_end", Long.class));
        out.put("revenue30dPaise", jdbc.queryForObject("SELECT COALESCE(SUM(amount_paise),0) FROM payments WHERE status = 'PAID' "
                + "AND paid_at > now() - interval '30 days'", Long.class));
        out.put("uploads24h", jdbc.queryForObject("SELECT COUNT(*) FROM storage_ledger WHERE event_type = 'COMMIT' "
                + "AND created_at > now() - interval '24 hours'", Long.class));
        out.put("failedUploads24h", jdbc.queryForObject("SELECT COUNT(*) FROM upload_sessions WHERE status IN ('ABORTED','EXPIRED') "
                + "AND created_at > now() - interval '24 hours'", Long.class));
        out.put("scanBacklog", jdbc.queryForObject("SELECT COUNT(*) FROM files WHERE status = 'ACTIVE' AND scan_status = 'PENDING'", Long.class));
        out.put("quarantined", jdbc.queryForObject("SELECT COUNT(*) FROM files WHERE scan_status = 'QUARANTINED'", Long.class));
        out.put("planDistribution", jdbc.queryForList("SELECT p.code, p.name, COUNT(*) AS tenants FROM subscriptions s "
                + "JOIN plans p ON p.id = s.plan_id WHERE s.status IN ('ACTIVE','GRACE_PERIOD','RESTRICTED') GROUP BY p.code, p.name, p.sort_order ORDER BY p.sort_order"));
        out.put("signupsByDay", jdbc.queryForList("SELECT to_char(date_trunc('day', created_at), 'YYYY-MM-DD') AS day, COUNT(*) AS count "
                + "FROM users WHERE created_at > now() - interval '30 days' GROUP BY 1 ORDER BY 1"));
        out.put("lastReconciliation", jdbc.queryForList("SELECT started_at AS \"startedAt\", tenants_checked AS \"tenantsChecked\", "
                + "mismatches FROM reconciliation_runs ORDER BY started_at DESC LIMIT 1").stream().findFirst().orElse(null));
        return out;
    }

    @GetMapping("/alerts")
    public List<Map<String, Object>> alerts() {
        List<Map<String, Object>> out = new ArrayList<>();
        jdbc.queryForList("SELECT f.id, f.name, t.name AS tenant, r.detail, r.scanned_at FROM malware_scan_results r "
                + "JOIN files f ON f.id = r.file_id JOIN tenants t ON t.id = r.tenant_id WHERE r.verdict = 'QUARANTINED' "
                + "AND r.scanned_at > now() - interval '7 days' ORDER BY r.scanned_at DESC LIMIT 20")
                .forEach(r -> out.add(alert("critical", "Quarantined file", r.get("tenant") + ": " + r.get("name") + " — " + r.get("detail"), r.get("scanned_at"))));
        jdbc.queryForList("SELECT t.name, p.amount_paise, p.created_at FROM payments p JOIN tenants t ON t.id = p.tenant_id "
                + "WHERE p.status = 'FAILED' AND p.created_at > now() - interval '7 days' ORDER BY p.created_at DESC LIMIT 20")
                .forEach(r -> out.add(alert("warning", "Payment failed", r.get("name") + " — ₹" + ((Number) r.get("amount_paise")).longValue() / 100, r.get("created_at"))));
        jdbc.queryForList("SELECT t.name, s.status, s.grace_until FROM subscriptions s JOIN tenants t ON t.id = s.tenant_id "
                + "WHERE s.status IN ('GRACE_PERIOD','RESTRICTED')")
                .forEach(r -> out.add(alert("warning", "Subscription " + r.get("status"), String.valueOf(r.get("name")), r.get("grace_until"))));
        jdbc.queryForList("""
                SELECT t.name, su.used_bytes, p.storage_limit_bytes FROM storage_usage su JOIN tenants t ON t.id = su.tenant_id
                JOIN LATERAL (SELECT p.storage_limit_bytes FROM subscriptions s JOIN plans p ON p.id = s.plan_id
                  WHERE s.tenant_id = t.id AND s.status IN ('ACTIVE','GRACE_PERIOD','RESTRICTED') ORDER BY s.created_at DESC LIMIT 1) p ON true
                WHERE su.used_bytes > p.storage_limit_bytes * 0.9
                """).forEach(r -> out.add(alert("info", "Tenant near quota", r.get("name") + " is above 90% of its plan", null)));
        jdbc.queryForList("SELECT started_at, mismatches, detail FROM reconciliation_runs WHERE mismatches > 0 "
                + "AND started_at > now() - interval '7 days' ORDER BY started_at DESC LIMIT 5")
                .forEach(r -> out.add(alert("warning", "Usage reconciliation corrected " + r.get("mismatches") + " tenant(s)",
                        String.valueOf(r.get("detail")), r.get("started_at"))));
        Long backlog = jdbc.queryForObject("SELECT COUNT(*) FROM files WHERE status = 'ACTIVE' AND scan_status = 'PENDING' "
                + "AND updated_at < now() - interval '10 minutes'", Long.class);
        if (backlog != null && backlog > 0) out.add(alert("critical", "Malware scan backlog", backlog + " file(s) waiting over 10 minutes", null));
        return out;
    }

    private static Map<String, Object> alert(String severity, String title, String detail, Object at) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("severity", severity);
        m.put("title", title);
        m.put("detail", detail);
        m.put("at", at);
        return m;
    }

    @GetMapping("/plans")
    public List<Plan> plans() {
        return plans.findAllByOrderBySortOrderAsc();
    }

    @PatchMapping("/plans/{code}")
    @Transactional
    public Plan updatePlan(@PathVariable String code, @RequestBody PlanUpdate req) {
        Plan p = plans.findByCode(code).orElseThrow(() -> ApiException.notFound("Plan"));
        if (req.pricePaise() != null) p.setPricePaise(req.pricePaise());
        if (req.active() != null) {
            if ("FREE".equals(code) && !req.active()) throw ApiException.badRequest("FREE_REQUIRED", "The Free plan can't be deactivated");
            p.setActive(req.active());
        }
        if (req.storageLimitBytes() != null) p.setStorageLimitBytes(req.storageLimitBytes());
        if (req.maxUsers() != null) p.setMaxUsers(req.maxUsers());
        if (req.maxFileBytes() != null) p.setMaxFileBytes(req.maxFileBytes());
        if (req.maxShareLinks() != null) p.setMaxShareLinks(req.maxShareLinks());
        if (req.monthlyDownloadBytes() != null) p.setMonthlyDownloadBytes(req.monthlyDownloadBytes());
        AuthUser admin = CurrentUser.get();
        audit.record(admin.tenantId(), admin.userId(), "ADMIN_PLAN_UPDATED", "PLAN", p.getId(), code);
        return p;
    }

    @GetMapping("/payments")
    public PageResponse<Map<String, Object>> payments(@RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "25") int size) {
        Map<UUID, Plan> planMap = new HashMap<>();
        plans.findAll().forEach(p -> planMap.put(p.getId(), p));
        Map<UUID, String> tenantNames = new HashMap<>();
        return PageResponse.of(payments.findAllByOrderByCreatedAtDesc(PageRequest.of(page, Math.min(size, 100))), p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            var dto = billing.toDto(p, planMap.get(p.getPlanId()));
            m.put("payment", dto);
            m.put("tenant", tenantNames.computeIfAbsent(p.getTenantId(), id -> tenants.findById(id).map(Tenant::getName).orElse("")));
            return m;
        });
    }

    @GetMapping("/support")
    public List<Map<String, Object>> support() {
        return jdbc.queryForList("SELECT s.id, s.subject, s.message, s.status, s.created_at AS \"createdAt\", u.email, t.name AS tenant "
                + "FROM support_tickets s LEFT JOIN users u ON u.id = s.user_id LEFT JOIN tenants t ON t.id = s.tenant_id "
                + "ORDER BY s.created_at DESC LIMIT 200");
    }

    @PatchMapping("/support/{id}")
    @Transactional
    public SupportTicket updateTicket(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        SupportTicket t = tickets.findById(id).orElseThrow(() -> ApiException.notFound("Ticket"));
        String status = body.get("status");
        if (!List.of("OPEN", "IN_PROGRESS", "RESOLVED").contains(status)) throw ApiException.badRequest("INVALID_STATUS", "Invalid status");
        t.setStatus(status);
        return t;
    }

    @PostMapping("/reconcile")
    public Map<String, Object> reconcile() {
        WorkerJobs w = worker.getIfAvailable();
        if (w == null) throw ApiException.badRequest("WORKER_DISABLED", "The worker isn't running in this instance");
        return w.reconcile();
    }
}
