package com.cloudvault.storage;

import com.cloudvault.billing.EntitlementService;
import com.cloudvault.common.ApiException;
import com.cloudvault.domain.LedgerEntry;
import com.cloudvault.domain.Plan;
import com.cloudvault.domain.StorageUsage;
import com.cloudvault.repo.LedgerRepository;
import com.cloudvault.repo.StorageUsageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

/**
 * Quota is enforced atomically in the backend: Available = Plan quota − Used − Reserved (blueprint §11).
 * Every mutation locks the tenant's storage_usage row and writes an idempotent ledger entry.
 */
@Service
@RequiredArgsConstructor
public class QuotaService {
    private final StorageUsageRepository usageRepo;
    private final LedgerRepository ledger;
    private final EntitlementService entitlements;

    public record Usage(String plan, String planName, long quotaBytes, long usedBytes, long reservedBytes,
                        long availableBytes, double usagePercentage, long fileCount,
                        long downloadedBytesThisMonth, long monthlyDownloadBytes) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public StorageUsage lock(UUID tenantId) {
        return usageRepo.findForUpdate(tenantId).orElseGet(() -> usageRepo.save(new StorageUsage(tenantId)));
    }

    /** Must run inside the caller's transaction together with upload-session creation. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(UUID tenantId, long bytes, UUID uploadId) {
        if (bytes <= 0) throw ApiException.badRequest("INVALID_SIZE", "File size must be greater than zero");
        StorageUsage u = lock(tenantId);
        Plan plan = entitlements.currentPlan(tenantId);
        long available = plan.getStorageLimitBytes() - u.getUsedBytes() - u.getReservedBytes();
        if (bytes > available) {
            throw new ApiException(HttpStatus.INSUFFICIENT_STORAGE, "STORAGE_QUOTA_EXCEEDED",
                    "Not enough storage. Free up space or upgrade your plan.",
                    Map.of("availableBytes", Math.max(0, available), "requestedBytes", bytes));
        }
        u.setReservedBytes(u.getReservedBytes() + bytes);
        u.setUpdatedAt(Instant.now());
        entry(tenantId, null, "RESERVE", bytes, uploadId);
    }

    /** Converts a reservation into used bytes once the stored object is verified. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void commit(UUID tenantId, UUID fileId, long reservedBytes, long actualBytes, UUID uploadId, boolean newFile) {
        StorageUsage u = lock(tenantId);
        u.setReservedBytes(Math.max(0, u.getReservedBytes() - reservedBytes));
        u.setUsedBytes(u.getUsedBytes() + actualBytes);
        if (newFile) u.setFileCount(u.getFileCount() + 1);
        u.setUpdatedAt(Instant.now());
        entry(tenantId, fileId, "COMMIT", actualBytes, uploadId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void release(UUID tenantId, long reservedBytes, UUID uploadId, String reason) {
        StorageUsage u = lock(tenantId);
        u.setReservedBytes(Math.max(0, u.getReservedBytes() - reservedBytes));
        u.setUpdatedAt(Instant.now());
        entry(tenantId, null, reason, -reservedBytes, uploadId);
    }

    /** Frees bytes after permanent deletion (file purge or version expiry). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void free(UUID tenantId, UUID fileId, long bytes, int filesRemoved, String eventType, UUID referenceId) {
        StorageUsage u = lock(tenantId);
        u.setUsedBytes(Math.max(0, u.getUsedBytes() - bytes));
        u.setFileCount(Math.max(0, u.getFileCount() - filesRemoved));
        u.setUpdatedAt(Instant.now());
        entry(tenantId, fileId, eventType, -bytes, referenceId);
    }

    /** Enforces the plan's monthly download allowance (fair-use control on egress cost). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDownload(UUID tenantId, long bytes) {
        StorageUsage u = lock(tenantId);
        String month = YearMonth.now(ZoneOffset.UTC).toString();
        if (!month.equals(u.getDownloadMonth())) {
            u.setDownloadMonth(month);
            u.setDownloadedBytesMonth(0);
        }
        Plan plan = entitlements.currentPlan(tenantId);
        if (u.getDownloadedBytesMonth() + bytes > plan.getMonthlyDownloadBytes()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DOWNLOAD_LIMIT_EXCEEDED",
                    "This workspace has reached its monthly download allowance.");
        }
        u.setDownloadedBytesMonth(u.getDownloadedBytesMonth() + bytes);
    }

    @Transactional(readOnly = true)
    public Usage usage(UUID tenantId) {
        StorageUsage u = usageRepo.findById(tenantId).orElse(new StorageUsage(tenantId));
        Plan plan = entitlements.currentPlan(tenantId);
        long quota = plan.getStorageLimitBytes();
        long available = Math.max(0, quota - u.getUsedBytes() - u.getReservedBytes());
        double pct = quota == 0 ? 0 : Math.round((u.getUsedBytes() + u.getReservedBytes()) * 1000.0 / quota) / 10.0;
        String month = YearMonth.now(ZoneOffset.UTC).toString();
        long downloaded = month.equals(u.getDownloadMonth()) ? u.getDownloadedBytesMonth() : 0;
        return new Usage(plan.getCode(), plan.getName(), quota, u.getUsedBytes(), u.getReservedBytes(), available, pct,
                u.getFileCount(), downloaded, plan.getMonthlyDownloadBytes());
    }

    private void entry(UUID tenantId, UUID fileId, String type, long delta, UUID ref) {
        LedgerEntry e = new LedgerEntry();
        e.setTenantId(tenantId);
        e.setFileId(fileId);
        e.setEventType(type);
        e.setDeltaBytes(delta);
        e.setReferenceId(ref);
        ledger.save(e);
    }
}
