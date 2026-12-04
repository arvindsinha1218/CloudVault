package com.cloudvault.drive;

import com.cloudvault.domain.*;
import com.cloudvault.drive.DriveDtos.FileDto;
import com.cloudvault.drive.DriveDtos.FolderDto;
import com.cloudvault.repo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Batch-enriches file rows with owner, star, sharing and access information (no N+1 queries). */
@Component
@RequiredArgsConstructor
public class FileMapper {
    private final UserRepository users;
    private final FileStarRepository stars;
    private final SharedLinkRepository links;
    private final FilePermissionRepository permissions;
    private final TenantRepository tenants;

    public List<FileDto> toDtos(Collection<FileEntity> files, UUID viewerId, UUID viewerTenantId) {
        if (files.isEmpty()) return List.of();
        Set<UUID> ids = files.stream().map(FileEntity::getId).collect(Collectors.toSet());
        Map<UUID, User> owners = users.findAllById(files.stream().map(FileEntity::getOwnerId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        Set<UUID> starred = stars.findByUserIdAndFileIdIn(viewerId, ids).stream().map(FileStar::getFileId).collect(Collectors.toSet());
        Set<UUID> shared = new HashSet<>(links.activeFileIds(ids, Instant.now()));
        shared.addAll(permissions.sharedFileIds(ids));
        Map<UUID, String> myPerms = permissions.findByPrincipalIdAndFileIdIn(viewerId, ids).stream()
                .collect(Collectors.toMap(FilePermission::getFileId, FilePermission::getPermission));
        Map<UUID, String> tenantNames = new HashMap<>();
        return files.stream().map(f -> {
            boolean external = !f.getTenantId().equals(viewerTenantId);
            String access = external ? myPerms.getOrDefault(f.getId(), "VIEW") : "MEMBER";
            String workspace = external
                    ? tenantNames.computeIfAbsent(f.getTenantId(), t -> tenants.findById(t).map(Tenant::getName).orElse(""))
                    : null;
            User owner = owners.get(f.getOwnerId());
            return new FileDto(f.getId(), f.getName(), f.getMimeType(), f.getSizeBytes(), external ? null : f.getFolderId(),
                    f.getOwnerId(), owner == null ? null : displayName(owner), f.getCreatedAt(), f.getUpdatedAt(),
                    f.getLastAccessedAt(), f.getScanStatus(), starred.contains(f.getId()), shared.contains(f.getId()),
                    f.getVersion(), f.getDeletedAt(), access, workspace);
        }).toList();
    }

    public FileDto toDto(FileEntity f, UUID viewerId, UUID viewerTenantId) {
        return toDtos(List.of(f), viewerId, viewerTenantId).get(0);
    }

    public static FolderDto toDto(Folder f) {
        return new FolderDto(f.getId(), f.getName(), f.getParentId(), f.getCreatedAt(), f.getUpdatedAt(), f.getVersion(),
                f.getDeletedAt());
    }

    static String displayName(User u) {
        return u.getFullName() == null || u.getFullName().isBlank() ? u.getEmail() : u.getFullName();
    }
}
