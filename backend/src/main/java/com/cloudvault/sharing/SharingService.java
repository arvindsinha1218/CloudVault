package com.cloudvault.sharing;

import com.cloudvault.audit.AuditService;
import com.cloudvault.billing.EntitlementService;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.AppProperties;
import com.cloudvault.common.Crypto;
import com.cloudvault.domain.*;
import com.cloudvault.drive.AccessService;
import com.cloudvault.drive.AccessService.Level;
import com.cloudvault.drive.DownloadService;
import com.cloudvault.drive.DriveDtos.DownloadUrl;
import com.cloudvault.notification.NotificationService;
import com.cloudvault.repo.*;
import com.cloudvault.security.AuthUser;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SharingService {
    private final SharedLinkRepository links;
    private final FilePermissionRepository permissions;
    private final FileRepository files;
    private final UserRepository users;
    private final AccessService access;
    private final DownloadService downloads;
    private final EntitlementService entitlements;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AppProperties props;

    public record CreateLinkRequest(@Min(1) @Max(365) Integer expiresInDays, @Size(min = 4, max = 128) String password,
                                    @Min(1) @Max(100000) Integer maxDownloads) {}

    public record LinkDto(UUID id, UUID fileId, String fileName, String url, Instant createdAt, Instant expiresAt,
                          boolean passwordProtected, Integer maxDownloads, int downloadCount, Instant revokedAt,
                          String status, String createdBy) {}

    public record GrantRequest(@NotBlank @Email String email, @NotBlank @Pattern(regexp = "VIEW|EDIT") String permission) {}

    public record PermissionDto(UUID id, UUID userId, String email, String fullName, String permission, Instant createdAt) {}

    public record PublicFileDto(String fileName, long sizeBytes, String mimeType, boolean requiresPassword,
                                Instant expiresAt, String sharedBy, boolean available, String unavailableReason) {}

    // ------------------------------------------------------------------ links

    @Transactional
    public LinkDto createLink(AuthUser user, UUID fileId, CreateLinkRequest req) {
        FileEntity f = access.ownedFile(user, fileId, Level.WRITE);
        if (f.getDeletedAt() != null) throw ApiException.badRequest("IN_TRASH", "Restore the file before sharing it");
        Plan plan = entitlements.currentPlan(user.tenantId());
        if (links.countActive(user.tenantId(), Instant.now()) >= plan.getMaxShareLinks()) {
            throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "SHARE_LINK_LIMIT",
                    "Your plan allows " + plan.getMaxShareLinks() + " active links. Revoke a link or upgrade.");
        }
        if (req.password() != null && !req.password().isBlank() && !plan.isPasswordLinks()) {
            throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "PLAN_FEATURE_UNAVAILABLE",
                    "Password-protected links need a paid plan.");
        }
        String token = Crypto.randomToken();          // 256-bit; only the hash is stored
        SharedLink l = new SharedLink();
        l.setTenantId(user.tenantId());
        l.setFileId(f.getId());
        l.setCreatedBy(user.userId());
        l.setTokenHash(Crypto.sha256Hex(token));
        int days = req.expiresInDays() == null ? 7 : req.expiresInDays();
        l.setExpiresAt(Instant.now().plus(Duration.ofDays(days)));
        if (req.password() != null && !req.password().isBlank()) l.setPasswordHash(encoder.encode(req.password()));
        l.setMaxDownloads(req.maxDownloads());
        links.save(l);
        audit.record(user.tenantId(), user.userId(), "SHARE_LINK_CREATED", "FILE", f.getId(),
                f.getName() + " expires in " + days + "d" + (l.getPasswordHash() != null ? ", password" : ""));
        return toDto(l, f, props.publicWebUrl() + "/s/" + token, Map.of());
    }

    @Transactional(readOnly = true)
    public List<LinkDto> listLinks(AuthUser user, UUID fileId) {
        List<SharedLink> list = fileId == null
                ? links.findByTenantIdOrderByCreatedAtDesc(user.tenantId())
                : links.findByFileIdOrderByCreatedAtDesc(access.ownedFile(user, fileId, Level.READ).getId());
        if (!user.isTenantAdmin()) list = list.stream().filter(l -> l.getCreatedBy().equals(user.userId())).toList();
        Map<UUID, FileEntity> fileMap = new HashMap<>();
        files.findAllById(list.stream().map(SharedLink::getFileId).toList()).forEach(f -> fileMap.put(f.getId(), f));
        Map<UUID, String> creators = new HashMap<>();
        users.findAllById(list.stream().map(SharedLink::getCreatedBy).toList()).forEach(u -> creators.put(u.getId(), u.getEmail()));
        return list.stream().filter(l -> fileMap.containsKey(l.getFileId()))
                .map(l -> toDto(l, fileMap.get(l.getFileId()), null, creators)).toList();
    }

    @Transactional
    public void revoke(AuthUser user, UUID linkId) {
        SharedLink l = links.findById(linkId).filter(x -> x.getTenantId().equals(user.tenantId()))
                .orElseThrow(() -> ApiException.notFound("Share link"));
        if (!l.getCreatedBy().equals(user.userId()) && !user.isTenantAdmin()) {
            throw ApiException.forbidden("Only the creator or a workspace admin can revoke this link");
        }
        if (l.getRevokedAt() == null) {
            l.setRevokedAt(Instant.now());
            audit.record(user.tenantId(), user.userId(), "SHARE_LINK_REVOKED", "FILE", l.getFileId(), linkId.toString());
        }
    }

    // ------------------------------------------------------------------ public access

    @Transactional(readOnly = true)
    public PublicFileDto publicInfo(String token) {
        SharedLink l = links.findByTokenHash(Crypto.sha256Hex(token)).orElseThrow(() -> ApiException.notFound("Link"));
        FileEntity f = files.findById(l.getFileId()).orElseThrow(() -> ApiException.notFound("Link"));
        String reason = unavailableReason(l, f);
        String sharedBy = users.findById(l.getCreatedBy()).map(u -> u.getFullName() == null ? "A CloudVault user" : u.getFullName()).orElse(null);
        if (reason != null && !"SCAN_PENDING".equals(reason)) {
            return new PublicFileDto(null, 0, null, false, l.getExpiresAt(), sharedBy, false, reason);
        }
        return new PublicFileDto(f.getName(), f.getSizeBytes(), f.getMimeType(), l.getPasswordHash() != null,
                l.getExpiresAt(), sharedBy, reason == null, reason);
    }

    @Transactional
    public DownloadUrl publicDownload(String token, String password, String disposition) {
        SharedLink l = links.findByTokenHash(Crypto.sha256Hex(token)).orElseThrow(() -> ApiException.notFound("Link"));
        FileEntity f = files.findById(l.getFileId()).orElseThrow(() -> ApiException.notFound("Link"));
        String reason = unavailableReason(l, f);
        if (reason != null) throw new ApiException(HttpStatus.GONE, reason, "This link is no longer available");
        if (l.getPasswordHash() != null && (password == null || !encoder.matches(password, l.getPasswordHash()))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "LINK_PASSWORD_INVALID", "Incorrect password");
        }
        boolean preview = "inline".equals(disposition);
        if (!preview && links.claimDownload(l.getId()) == 0) {
            throw new ApiException(HttpStatus.GONE, "LINK_DOWNLOAD_LIMIT", "This link has reached its download limit");
        }
        DownloadUrl url = downloads.issue(f, disposition);
        audit.record(f.getTenantId(), null, preview ? "SHARE_LINK_PREVIEWED" : "SHARE_LINK_DOWNLOADED", "FILE", f.getId(), l.getId().toString());
        return url;
    }

    private String unavailableReason(SharedLink l, FileEntity f) {
        if (l.getRevokedAt() != null) return "LINK_REVOKED";
        if (l.getExpiresAt() != null && l.getExpiresAt().isBefore(Instant.now())) return "LINK_EXPIRED";
        if (l.getMaxDownloads() != null && l.getDownloadCount() >= l.getMaxDownloads()) return "LINK_DOWNLOAD_LIMIT";
        if (f.getDeletedAt() != null || !"ACTIVE".equals(f.getStatus())) return "FILE_UNAVAILABLE";
        if ("QUARANTINED".equals(f.getScanStatus())) return "FILE_QUARANTINED";
        if (!"CLEAN".equals(f.getScanStatus())) return "SCAN_PENDING";
        return null;
    }

    // ------------------------------------------------------------------ direct (user) sharing

    @Transactional
    public PermissionDto grant(AuthUser user, UUID fileId, GrantRequest req) {
        FileEntity f = access.ownedFile(user, fileId, Level.WRITE);
        User target = users.findByEmailIgnoreCase(req.email().strip())
                .orElseThrow(() -> ApiException.badRequest("USER_NOT_FOUND",
                        "No CloudVault account uses that email. Share a link instead, or ask them to sign up."));
        if (target.getId().equals(user.userId())) throw ApiException.badRequest("SELF_SHARE", "You already own this file");
        FilePermission p = permissions.findByFileIdAndPrincipalId(fileId, target.getId()).orElseGet(FilePermission::new);
        p.setTenantId(f.getTenantId());
        p.setFileId(f.getId());
        p.setPrincipalId(target.getId());
        p.setPermission(req.permission());
        p.setGrantedBy(user.userId());
        permissions.save(p);
        audit.record(user.tenantId(), user.userId(), "PERMISSION_GRANTED", "FILE", f.getId(), target.getEmail() + " " + req.permission());
        notifications.notify(target, "shareActivity", user.email() + " shared \"" + f.getName() + "\" with you",
                "Open CloudVault to view it under Shared with me: " + props.publicWebUrl() + "/shared");
        return toDto(p, target);
    }

    @Transactional(readOnly = true)
    public List<PermissionDto> permissions(AuthUser user, UUID fileId) {
        FileEntity f = access.ownedFile(user, fileId, Level.READ);
        return permissions.findByFileIdOrderByCreatedAtAsc(f.getId()).stream()
                .map(p -> toDto(p, users.findById(p.getPrincipalId()).orElseThrow())).toList();
    }

    @Transactional
    public void revokePermission(AuthUser user, UUID fileId, UUID permissionId) {
        FileEntity f = access.ownedFile(user, fileId, Level.WRITE);
        FilePermission p = permissions.findById(permissionId).filter(x -> x.getFileId().equals(f.getId()))
                .orElseThrow(() -> ApiException.notFound("Permission"));
        permissions.delete(p);
        audit.record(user.tenantId(), user.userId(), "PERMISSION_REVOKED", "FILE", f.getId(), p.getPrincipalId().toString());
    }

    private PermissionDto toDto(FilePermission p, User u) {
        return new PermissionDto(p.getId(), u.getId(), u.getEmail(), u.getFullName(), p.getPermission(), p.getCreatedAt());
    }

    private LinkDto toDto(SharedLink l, FileEntity f, String url, Map<UUID, String> creators) {
        String status = l.getRevokedAt() != null ? "REVOKED"
                : l.getExpiresAt() != null && l.getExpiresAt().isBefore(Instant.now()) ? "EXPIRED"
                : l.getMaxDownloads() != null && l.getDownloadCount() >= l.getMaxDownloads() ? "EXHAUSTED" : "ACTIVE";
        return new LinkDto(l.getId(), f.getId(), f.getName(), url, l.getCreatedAt(), l.getExpiresAt(),
                l.getPasswordHash() != null, l.getMaxDownloads(), l.getDownloadCount(), l.getRevokedAt(), status,
                creators.get(l.getCreatedBy()));
    }
}
