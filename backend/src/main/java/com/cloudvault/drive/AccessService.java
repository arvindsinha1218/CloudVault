package com.cloudvault.drive;

import com.cloudvault.common.ApiException;
import com.cloudvault.domain.FileEntity;
import com.cloudvault.domain.FilePermission;
import com.cloudvault.domain.Folder;
import com.cloudvault.repo.FilePermissionRepository;
import com.cloudvault.repo.FileRepository;
import com.cloudvault.repo.FolderRepository;
import com.cloudvault.repo.TenantRepository;
import com.cloudvault.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * Authorises every read/write/share/download. Access is granted by membership of the owning tenant
 * (role-based) or by an explicit file permission. Unauthorised resources are reported as "not found".
 */
@Service
@RequiredArgsConstructor
public class AccessService {
    private final FileRepository files;
    private final FolderRepository folders;
    private final FilePermissionRepository permissions;
    private final TenantRepository tenants;

    public enum Level { READ, WRITE }

    public record FileAccess(FileEntity file, boolean member, String permission) {
        public boolean canEdit() {
            return member || "EDIT".equals(permission);
        }
    }

    public FileAccess file(AuthUser user, UUID fileId, Level level) {
        FileEntity f = files.findById(fileId).orElseThrow(() -> ApiException.notFound("File"));
        if (f.getTenantId().equals(user.tenantId())) {
            if (level == Level.WRITE && !user.canWrite()) {
                throw ApiException.forbidden("Your role in this workspace is read-only");
            }
            return new FileAccess(f, true, null);
        }
        Optional<FilePermission> p = permissions.findByFileIdAndPrincipalId(fileId, user.userId());
        boolean tenantActive = tenants.findById(f.getTenantId()).map(t -> "ACTIVE".equals(t.getStatus())).orElse(false);
        if (p.isEmpty() || !tenantActive) throw ApiException.notFound("File");
        if (level == Level.WRITE && !"EDIT".equals(p.get().getPermission())) {
            throw ApiException.forbidden("You have view-only access to this file");
        }
        return new FileAccess(f, false, p.get().getPermission());
    }

    /** Files that only tenant members (not external collaborators) may manage: delete, move, share. */
    public FileEntity ownedFile(AuthUser user, UUID fileId, Level level) {
        FileEntity f = files.findByIdAndTenantId(fileId, user.tenantId()).orElseThrow(() -> ApiException.notFound("File"));
        if (level == Level.WRITE && !user.canWrite()) throw ApiException.forbidden("Your role in this workspace is read-only");
        return f;
    }

    public Folder folder(AuthUser user, UUID folderId, Level level) {
        Folder f = folders.findByIdAndTenantId(folderId, user.tenantId()).orElseThrow(() -> ApiException.notFound("Folder"));
        if (level == Level.WRITE && !user.canWrite()) throw ApiException.forbidden("Your role in this workspace is read-only");
        return f;
    }

    public Folder liveFolder(AuthUser user, UUID folderId, Level level) {
        Folder f = folder(user, folderId, level);
        if (f.getDeletedAt() != null) throw ApiException.notFound("Folder");
        return f;
    }
}
