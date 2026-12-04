package com.cloudvault.drive;

import com.cloudvault.audit.AuditService;
import com.cloudvault.billing.EntitlementService;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.AppProperties;
import com.cloudvault.common.FileNames;
import com.cloudvault.domain.*;
import com.cloudvault.drive.AccessService.Level;
import com.cloudvault.drive.DriveDtos.*;
import com.cloudvault.repo.*;
import com.cloudvault.security.AuthUser;
import com.cloudvault.storage.ObjectKeys;
import com.cloudvault.storage.QuotaService;
import com.cloudvault.storage.StorageProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Direct-to-object-storage upload flow (blueprint §4 + §11):
 * initiate → reserve quota atomically → short-lived upload URL → client uploads directly →
 * complete → verify object size/checksum → commit usage → queue malware scan.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadService {
    private final UploadSessionRepository sessions;
    private final FileRepository files;
    private final FileVersionRepository versions;
    private final AccessService access;
    private final QuotaService quota;
    private final EntitlementService entitlements;
    private final StorageProvider storage;
    private final AuditService audit;
    private final FileMapper mapper;
    private final AppProperties props;

    @Transactional
    public InitiateUploadResponse initiate(AuthUser user, InitiateUploadRequest req, String idempotencyKey) {
        if (!user.canWrite()) throw ApiException.forbidden("Your role in this workspace is read-only");
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<UploadSession> existing = sessions.findByTenantIdAndUserIdAndIdempotencyKey(user.tenantId(), user.userId(), idempotencyKey);
            if (existing.isPresent() && "PENDING".equals(existing.get().getStatus())
                    && existing.get().getExpiresAt().isAfter(Instant.now())) {
                return response(existing.get());
            }
            if (existing.isPresent()) throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED", "This upload was already processed");
        }
        if (entitlements.uploadsRestricted(user.tenantId())) {
            throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "SUBSCRIPTION_RESTRICTED",
                    "Uploads are paused because your subscription payment is overdue. Downloads still work.");
        }
        Plan plan = entitlements.currentPlan(user.tenantId());
        if (req.sizeBytes() > plan.getMaxFileBytes()) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                    "Files on the " + plan.getName() + " plan can be up to " + human(plan.getMaxFileBytes()) + ".",
                    Map.of("maxFileBytes", plan.getMaxFileBytes()));
        }
        long active = sessions.countByUserIdAndStatusAndExpiresAtAfter(user.userId(), "PENDING", Instant.now());
        if (active >= props.storage().maxConcurrentUploadsPerUser()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_UPLOADS",
                    "Too many uploads in progress. Wait for some to finish.");
        }
        if (req.folderId() != null) access.liveFolder(user, req.folderId(), Level.WRITE);
        String name = FileNames.sanitize(req.fileName());

        // Same name in the same folder → new version of the existing file.
        Optional<FileEntity> existing = req.folderId() == null
                ? files.findFirstByTenantIdAndFolderIdIsNullAndNameIgnoreCaseAndDeletedAtIsNull(user.tenantId(), name)
                : files.findFirstByTenantIdAndFolderIdAndNameIgnoreCaseAndDeletedAtIsNull(user.tenantId(), req.folderId(), name);
        UUID fileId = existing.map(FileEntity::getId).orElseGet(UUID::randomUUID);
        String objectKey = existing.isPresent()
                ? ObjectKeys.version(props.environment(), user.tenantId(), fileId, UUID.randomUUID())
                : ObjectKeys.original(props.environment(), user.tenantId(), fileId);

        UploadSession s = new UploadSession();
        s.setTenantId(user.tenantId());
        s.setUserId(user.userId());
        s.setFileId(fileId);
        s.setFolderId(req.folderId());
        s.setFileName(name);
        s.setMimeType(FileNames.mimeFromExtension(name));   // browser MIME is not trusted
        s.setObjectKey(objectKey);
        s.setReservedBytes(req.sizeBytes());
        s.setChecksumSha256(req.checksumSha256() == null ? null : req.checksumSha256().toLowerCase());
        s.setReplacesFileId(existing.map(FileEntity::getId).orElse(null));
        s.setIdempotencyKey(idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey);
        s.setExpiresAt(Instant.now().plus(Duration.ofMinutes(props.storage().uploadSessionTtlMinutes())));
        // Reservation and session creation commit in one transaction; URL is issued only after both succeed.
        quota.reserve(user.tenantId(), req.sizeBytes(), s.getId());
        sessions.save(s);
        return response(s);
    }

    private InitiateUploadResponse response(UploadSession s) {
        var url = storage.createUploadUrl(s.getObjectKey(), s.getMimeType(), s.getReservedBytes());
        return new InitiateUploadResponse(s.getId(), s.getFileId(), "SINGLE", url.url(), url.method(), url.headers(),
                url.expiresAt(), s.getReplacesFileId() != null);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public DriveDtos.FileDto complete(AuthUser user, UUID uploadId) {
        UploadSession s = sessions.findByIdAndTenantIdAndUserId(uploadId, user.tenantId(), user.userId())
                .orElseThrow(() -> ApiException.notFound("Upload"));
        if (!"PENDING".equals(s.getStatus())) throw ApiException.conflict("UPLOAD_NOT_PENDING", "This upload is already " + s.getStatus().toLowerCase());
        if (s.getExpiresAt().isBefore(Instant.now())) {
            fail(s, "EXPIRED");
            throw ApiException.badRequest("UPLOAD_EXPIRED", "The upload session expired. Please upload again.");
        }
        // Never trust client-reported size: verify the stored object.
        StorageProvider.ObjectInfo info = storage.head(s.getObjectKey())
                .orElseThrow(() -> ApiException.badRequest("UPLOAD_MISSING", "The file hasn't finished uploading yet"));
        if (info.size() != s.getReservedBytes()) {
            fail(s, "ABORTED");
            throw ApiException.badRequest("SIZE_MISMATCH", "The uploaded file size doesn't match. Please retry.");
        }
        if (s.getChecksumSha256() != null && info.sha256() != null && !s.getChecksumSha256().equals(info.sha256())) {
            fail(s, "ABORTED");
            throw ApiException.badRequest("CHECKSUM_MISMATCH", "The file was corrupted in transit. Please retry.");
        }
        String mime = FileNames.resolveMime(s.getFileName(), storage.readPrefix(s.getObjectKey(), 512));
        String checksum = info.sha256() != null ? info.sha256() : s.getChecksumSha256();

        FileEntity file;
        boolean newFile;
        Optional<FileEntity> replaced = s.getReplacesFileId() == null ? Optional.empty()
                : files.findByIdAndTenantId(s.getReplacesFileId(), s.getTenantId()).filter(f -> f.getDeletedAt() == null);
        if (replaced.isPresent()) {
            file = replaced.get();
            FileVersion v = new FileVersion();       // previous content becomes a retained version (counts toward quota)
            v.setTenantId(file.getTenantId());
            v.setFileId(file.getId());
            v.setObjectKey(file.getObjectKey());
            v.setSizeBytes(file.getSizeBytes());
            v.setChecksumSha256(file.getChecksumSha256());
            v.setMimeType(file.getMimeType());
            v.setCreatedBy(file.getOwnerId());
            v.setCreatedAt(file.getUpdatedAt());
            versions.save(v);
            newFile = false;
        } else {
            file = new FileEntity();
            file.setId(s.getFileId());
            file.setTenantId(s.getTenantId());
            file.setFolderId(s.getFolderId());
            file.setOwnerId(s.getUserId());
            file.setName(s.getFileName());
            newFile = true;
        }
        file.setObjectKey(s.getObjectKey());
        file.setSizeBytes(info.size());
        file.setChecksumSha256(checksum);
        file.setMimeType(mime);
        file.setStatus("ACTIVE");
        file.setScanStatus("PENDING");          // released only after the malware scan passes
        file.setUpdatedAt(Instant.now());
        files.save(file);
        quota.commit(s.getTenantId(), file.getId(), s.getReservedBytes(), info.size(), s.getId(), newFile);
        s.setStatus("COMPLETED");
        audit.record(s.getTenantId(), user.userId(), newFile ? "FILE_UPLOADED" : "FILE_VERSION_UPLOADED", "FILE",
                file.getId(), file.getName() + " (" + info.size() + " bytes)");
        files.flush();
        return mapper.toDto(file, user.userId(), user.tenantId());
    }

    @Transactional
    public void abort(AuthUser user, UUID uploadId) {
        UploadSession s = sessions.findByIdAndTenantIdAndUserId(uploadId, user.tenantId(), user.userId())
                .orElseThrow(() -> ApiException.notFound("Upload"));
        if ("PENDING".equals(s.getStatus())) fail(s, "ABORTED");
    }

    /** Releases the reservation and schedules object cleanup. Used by abort, failures and the expiry job. */
    @Transactional
    public void fail(UploadSession s, String status) {
        s.setStatus(status);
        quota.release(s.getTenantId(), s.getReservedBytes(), s.getId(), "RELEASE_" + status);
        try {
            storage.delete(s.getObjectKey());
        } catch (RuntimeException e) {
            log.warn("Could not delete object for upload {}: {}", s.getId(), e.getMessage());
        }
        sessions.save(s);
    }

    private static String human(long bytes) {
        if (bytes >= 1L << 30) return (bytes >> 30) + " GB";
        return (bytes >> 20) + " MB";
    }
}
