package com.cloudvault.storage;

import com.cloudvault.billing.EntitlementService;
import com.cloudvault.common.PageResponse;
import com.cloudvault.domain.LedgerEntry;
import com.cloudvault.domain.Plan;
import com.cloudvault.repo.LedgerRepository;
import com.cloudvault.security.AuthUser;
import com.cloudvault.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/storage")
@RequiredArgsConstructor
public class StorageController {
    private final QuotaService quota;
    private final EntitlementService entitlements;
    private final LedgerRepository ledger;
    private final JdbcTemplate jdbc;

    @GetMapping("/usage")
    public Map<String, Object> usage() {
        AuthUser u = CurrentUser.get();
        QuotaService.Usage usage = quota.usage(u.tenantId());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plan", usage.plan());
        out.put("planName", usage.planName());
        out.put("quotaBytes", usage.quotaBytes());
        out.put("usedBytes", usage.usedBytes());
        out.put("reservedBytes", usage.reservedBytes());
        out.put("availableBytes", usage.availableBytes());
        out.put("usagePercentage", usage.usagePercentage());
        out.put("fileCount", usage.fileCount());
        out.put("downloadedBytesThisMonth", usage.downloadedBytesThisMonth());
        out.put("monthlyDownloadBytes", usage.monthlyDownloadBytes());
        out.put("uploadsRestricted", entitlements.uploadsRestricted(u.tenantId()));
        out.put("breakdown", breakdown(u));
        return out;
    }

    @GetMapping("/quota")
    public Map<String, Object> quota() {
        Plan p = entitlements.currentPlan(CurrentUser.get().tenantId());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plan", p.getCode());
        out.put("quotaBytes", p.getStorageLimitBytes());
        out.put("maxFileBytes", p.getMaxFileBytes());
        out.put("maxUsers", p.getMaxUsers());
        out.put("maxShareLinks", p.getMaxShareLinks());
        out.put("passwordLinks", p.isPasswordLinks());
        out.put("versionDays", p.getVersionDays());
        out.put("trashDays", p.getTrashDays());
        out.put("monthlyDownloadBytes", p.getMonthlyDownloadBytes());
        return out;
    }

    @GetMapping("/ledger")
    public PageResponse<LedgerEntry> history(@RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "25") int size) {
        return PageResponse.of(ledger.findByTenantIdOrderByCreatedAtDesc(CurrentUser.get().tenantId(),
                PageRequest.of(page, Math.min(size, 100))), e -> e);
    }

    /** Usage breakdown by category, including trash and retained versions (both count toward quota). */
    private List<Map<String, Object>> breakdown(AuthUser u) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT CASE
                         WHEN deleted_at IS NOT NULL THEN 'Trash'
                         WHEN mime_type LIKE 'image/%' THEN 'Images'
                         WHEN mime_type LIKE 'video/%' THEN 'Videos'
                         WHEN mime_type LIKE 'audio/%' THEN 'Audio'
                         WHEN mime_type = 'application/pdf' OR mime_type LIKE 'text/%'
                              OR mime_type LIKE 'application/vnd.%' OR mime_type = 'application/msword' THEN 'Documents'
                         WHEN mime_type = 'application/zip' THEN 'Archives'
                         ELSE 'Other' END AS category,
                       COALESCE(SUM(size_bytes),0) AS bytes, COUNT(*) AS count
                FROM files WHERE tenant_id = ? AND status = 'ACTIVE'
                GROUP BY 1
                UNION ALL
                SELECT 'Versions', COALESCE(SUM(size_bytes),0), COUNT(*) FROM file_versions WHERE tenant_id = ?
                """, u.tenantId(), u.tenantId());
        return rows.stream().filter(r -> ((Number) r.get("count")).longValue() > 0).toList();
    }
}
