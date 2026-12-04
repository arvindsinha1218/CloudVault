package com.cloudvault.worker;

import com.cloudvault.billing.BillingService;
import com.cloudvault.billing.EntitlementService;
import com.cloudvault.domain.*;
import com.cloudvault.drive.DriveService;
import com.cloudvault.drive.UploadService;
import com.cloudvault.malware.MalwareScanner;
import com.cloudvault.notification.NotificationService;
import com.cloudvault.repo.*;
import com.cloudvault.storage.QuotaService;
import com.cloudvault.storage.StorageProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Background worker (blueprint §4/§13): malware scanning, expired-upload cleanup, recycle-bin and version
 * retention, subscription lifecycle and usage reconciliation. Runs in-process for dev, or as the separate
 * "worker" profile in production (set WORKER_ENABLED=false on API instances).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "cloudvault.worker.enabled", havingValue = "true", matchIfMissing = true)
public class WorkerJobs {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final FileRepository files;
    private final FileVersionRepository versions;
    private final FolderRepository folders;
    private final UploadSessionRepository uploads;
    private final ScanResultRepository scanResults;
    private final UserRepository users;
    private final MalwareScanner scanner;
    private final UploadService uploadService;
    private final DriveService drive;
    private final QuotaService quota;
    private final StorageProvider storage;
    private final BillingService billing;
    private final EntitlementService entitlements;
    private final NotificationService notifications;

    @Scheduled(fixedDelayString = "${cloudvault.worker.scan-interval-ms:5000}", initialDelay = 3000)
    public void scanPending() {
        for (int i = 0; i < 20; i++) {
            Boolean more = tx.execute(status -> {
                List<UUID> ids = jdbc.queryForList("SELECT id FROM files WHERE status = 'ACTIVE' AND scan_status = 'PENDING' "
                        + "ORDER BY updated_at LIMIT 1 FOR UPDATE SKIP LOCKED", UUID.class);
                if (ids.isEmpty()) return false;
                FileEntity f = files.findById(ids.get(0)).orElseThrow();
                MalwareScanner.Verdict v;
                try {
                    v = scanner.scan(f.getObjectKey(), f.getName(), f.getSizeBytes());
                } catch (RuntimeException e) {
                    v = new MalwareScanner.Verdict(false, "Object unreadable: " + e.getMessage());
                }
                f.setScanStatus(v.clean() ? "CLEAN" : "QUARANTINED");
                ScanResult r = new ScanResult();
                r.setTenantId(f.getTenantId());
                r.setFileId(f.getId());
                r.setObjectKey(f.getObjectKey());
                r.setVerdict(v.clean() ? "CLEAN" : "QUARANTINED");
                r.setEngine(MalwareScanner.ENGINE);
                r.setDetail(v.detail());
                scanResults.save(r);
                if (!v.clean()) {
                    String reason = v.detail();
                    log.warn("Quarantined file {} ({})", f.getId(), reason);
                    users.findById(f.getOwnerId()).ifPresent(u -> notifications.notify(u, "security",
                            "A file was blocked by our security scan",
                            "\"" + f.getName() + "\" was quarantined (" + reason + ") and can't be downloaded or shared."));
                }
                return true;
            });
            if (!Boolean.TRUE.equals(more)) return;
        }
    }

    @Scheduled(fixedDelayString = "${cloudvault.worker.cleanup-interval-ms:60000}", initialDelay = 10000)
    public void expireUploads() {
        for (UploadSession s : uploads.findTop100ByStatusAndExpiresAtBefore("PENDING", Instant.now())) {
            try {
                tx.executeWithoutResult(st -> uploadService.fail(uploads.findById(s.getId()).orElseThrow(), "EXPIRED"));
            } catch (RuntimeException e) {
                log.warn("Upload expiry failed for {}: {}", s.getId(), e.getMessage());
            }
        }
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 15000)
    public void subscriptionLifecycle() {
        try {
            billing.runLifecycle();
        } catch (RuntimeException e) {
            log.error("Subscription lifecycle run failed", e);
        }
    }

    /** Recycle-bin and version retention per plan (blueprint §3). */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 30000)
    public void retention() {
        List<UUID> tenants = jdbc.queryForList("SELECT DISTINCT tenant_id FROM files WHERE deleted_at IS NOT NULL "
                + "UNION SELECT DISTINCT tenant_id FROM folders WHERE deleted_at IS NOT NULL "
                + "UNION SELECT DISTINCT tenant_id FROM file_versions", UUID.class);
        for (UUID tenantId : tenants) {
            try {
                Plan plan = entitlements.currentPlan(tenantId);
                Timestamp trashCutoff = Timestamp.from(Instant.now().minusSeconds(plan.getTrashDays() * 86400L));
                Timestamp versionCutoff = Timestamp.from(Instant.now().minusSeconds(plan.getVersionDays() * 86400L));
                // Top-level trashed folders past retention (their subtrees go with them).
                for (UUID folderId : jdbc.queryForList("SELECT f.id FROM folders f WHERE f.tenant_id = ? AND f.deleted_at < ? "
                        + "AND (f.parent_id IS NULL OR NOT EXISTS (SELECT 1 FROM folders p WHERE p.id = f.parent_id AND p.deleted_at IS NOT NULL))",
                        UUID.class, tenantId, trashCutoff)) {
                    tx.executeWithoutResult(st -> drive.purgeFolderTree(tenantId, folderId));
                }
                for (UUID fileId : jdbc.queryForList("SELECT id FROM files WHERE tenant_id = ? AND deleted_at < ?",
                        UUID.class, tenantId, trashCutoff)) {
                    tx.executeWithoutResult(st -> files.findById(fileId).ifPresent(drive::purgeFileInternal));
                }
                for (UUID versionId : jdbc.queryForList("SELECT id FROM file_versions WHERE tenant_id = ? AND created_at < ?",
                        UUID.class, tenantId, versionCutoff)) {
                    tx.executeWithoutResult(st -> versions.findById(versionId).ifPresent(v -> {
                        storage.delete(v.getObjectKey());
                        quota.free(v.getTenantId(), v.getFileId(), v.getSizeBytes(), 0, "VERSION_EXPIRED", v.getId());
                        versions.delete(v);
                    }));
                }
            } catch (RuntimeException e) {
                log.error("Retention failed for tenant {}", tenantId, e);
            }
        }
    }

    /** Reconciles storage_usage with file + version metadata; corrections are written to the ledger. */
    @Scheduled(cron = "${cloudvault.worker.reconcile-cron:0 30 2 * * *}")
    public void scheduledReconcile() {
        reconcile();
    }

    public Map<String, Object> reconcile() {
        int checked = 0, mismatches = 0;
        StringBuilder detail = new StringBuilder();
        for (UUID tenantId : jdbc.queryForList("SELECT tenant_id FROM storage_usage", UUID.class)) {
            checked++;
            Integer fixed = tx.execute(st -> {
                StorageUsage u = quota.lock(tenantId);
                Long actualUsed = jdbc.queryForObject("SELECT COALESCE((SELECT SUM(size_bytes) FROM files WHERE tenant_id = ? AND status = 'ACTIVE'),0) "
                        + "+ COALESCE((SELECT SUM(size_bytes) FROM file_versions WHERE tenant_id = ?),0)", Long.class, tenantId, tenantId);
                Long actualReserved = jdbc.queryForObject("SELECT COALESCE(SUM(reserved_bytes),0) FROM upload_sessions "
                        + "WHERE tenant_id = ? AND status = 'PENDING'", Long.class, tenantId);
                Long actualFiles = jdbc.queryForObject("SELECT COUNT(*) FROM files WHERE tenant_id = ? AND status = 'ACTIVE'", Long.class, tenantId);
                boolean mismatch = u.getUsedBytes() != actualUsed || u.getReservedBytes() != actualReserved || u.getFileCount() != actualFiles;
                if (!mismatch) return 0;
                detail.append(tenantId).append(": used ").append(u.getUsedBytes()).append("->").append(actualUsed)
                        .append(", reserved ").append(u.getReservedBytes()).append("->").append(actualReserved).append("; ");
                jdbc.update("INSERT INTO storage_ledger (tenant_id, event_type, delta_bytes) VALUES (?, 'RECONCILE', ?)",
                        tenantId, actualUsed - u.getUsedBytes());
                u.setUsedBytes(actualUsed);
                u.setReservedBytes(actualReserved);
                u.setFileCount(actualFiles);
                u.setUpdatedAt(Instant.now());
                return 1;
            });
            mismatches += fixed == null ? 0 : fixed;
        }
        jdbc.update("INSERT INTO reconciliation_runs (tenants_checked, mismatches, detail) VALUES (?, ?, ?)",
                checked, mismatches, detail.length() > 4000 ? detail.substring(0, 4000) : detail.toString());
        if (mismatches > 0) log.warn("Reconciliation corrected {} tenant(s)", mismatches);
        return Map.of("tenantsChecked", checked, "mismatches", mismatches);
    }
}
