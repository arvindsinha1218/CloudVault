package com.cloudvault.drive;

import com.cloudvault.audit.AuditService;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.FileNames;
import com.cloudvault.domain.FileEntity;
import com.cloudvault.drive.AccessService.Level;
import com.cloudvault.drive.DriveDtos.DownloadUrl;
import com.cloudvault.security.AuthUser;
import com.cloudvault.storage.QuotaService;
import com.cloudvault.storage.StorageProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/** Download flow: authorise → check scan status → enforce allowance → short-lived URL → audit. */
@Service
@RequiredArgsConstructor
public class DownloadService {
    private final AccessService access;
    private final StorageProvider storage;
    private final QuotaService quota;
    private final AuditService audit;

    @Transactional
    public DownloadUrl forMember(AuthUser user, UUID fileId, String disposition) {
        FileEntity f = access.file(user, fileId, Level.READ).file();
        if (f.getDeletedAt() != null) throw ApiException.badRequest("IN_TRASH", "Restore the file to download it");
        DownloadUrl url = issue(f, disposition);
        f.setLastAccessedAt(Instant.now());
        audit.record(f.getTenantId(), user.userId(), "inline".equals(url.disposition()) ? "FILE_PREVIEWED" : "FILE_DOWNLOADED",
                "FILE", f.getId(), f.getName());
        return url;
    }

    /** Shared by member downloads and public share links. Caller must have authorised access. */
    @Transactional
    public DownloadUrl issue(FileEntity f, String disposition) {
        if (!"ACTIVE".equals(f.getStatus())) throw ApiException.conflict("FILE_NOT_READY", "This file isn't available");
        if ("QUARANTINED".equals(f.getScanStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FILE_QUARANTINED", "This file was blocked by the security scan");
        }
        if (!"CLEAN".equals(f.getScanStatus())) {
            throw ApiException.conflict("FILE_SCAN_PENDING", "This file is still being security-scanned. Try again in a moment.");
        }
        String disp = "inline".equals(disposition) && FileNames.INLINE_SAFE.contains(f.getMimeType()) ? "inline" : "attachment";
        quota.recordDownload(f.getTenantId(), f.getSizeBytes());
        var url = storage.createDownloadUrl(f.getObjectKey(), f.getName(), f.getMimeType(), disp);
        return new DownloadUrl(url.url(), url.expiresAt(), disp);
    }
}
