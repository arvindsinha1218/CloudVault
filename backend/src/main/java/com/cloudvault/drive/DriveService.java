package com.cloudvault.drive;

import com.cloudvault.audit.AuditService;
import com.cloudvault.billing.EntitlementService;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.FileNames;
import com.cloudvault.domain.*;
import com.cloudvault.drive.AccessService.Level;
import com.cloudvault.drive.DriveDtos.*;
import com.cloudvault.repo.*;
import com.cloudvault.security.AuthUser;
import com.cloudvault.storage.QuotaService;
import com.cloudvault.storage.StorageProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class DriveService {
    private final FolderRepository folders;
    private final FileRepository files;
    private final FileVersionRepository versions;
    private final FileStarRepository stars;
    private final SharedLinkRepository links;
    private final FilePermissionRepository permissions;
    private final UserRepository users;
    private final AccessService access;
    private final FileMapper mapper;
    private final AuditService audit;
    private final QuotaService quota;
    private final StorageProvider storage;
    private final EntitlementService entitlements;
    private final JdbcTemplate jdbc;

    private static final Map<String, String> SORT_FIELDS = Map.of(
            "name", "name", "updated", "updatedAt", "size", "sizeBytes", "created", "createdAt");

    // ------------------------------------------------------------------ listing

    @Transactional(readOnly = true)
    public FolderListing list(AuthUser user, UUID folderId, String sort, String dir, int page, int size) {
        Folder folder = folderId == null ? null : access.liveFolder(user, folderId, Level.READ);
        Sort.Direction direction = "desc".equalsIgnoreCase(dir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        String field = SORT_FIELDS.getOrDefault(sort == null ? "name" : sort, "name");
        PageRequest pr = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by(direction, field));

        List<Folder> subfolders = folderId == null
                ? folders.findByTenantIdAndParentIdIsNullAndDeletedAtIsNullOrderByNameAsc(user.tenantId())
                : folders.findByTenantIdAndParentIdAndDeletedAtIsNullOrderByNameAsc(user.tenantId(), folderId);
        Page<FileEntity> filePage = folderId == null
                ? files.findByTenantIdAndFolderIdIsNullAndDeletedAtIsNull(user.tenantId(), pr)
                : files.findByTenantIdAndFolderIdAndDeletedAtIsNull(user.tenantId(), folderId, pr);
        return new FolderListing(folder == null ? null : FileMapper.toDto(folder), breadcrumbs(user, folder),
                subfolders.stream().map(FileMapper::toDto).toList(),
                mapper.toDtos(filePage.getContent(), user.userId(), user.tenantId()),
                filePage.getTotalElements(), pr.getPageNumber(), pr.getPageSize());
    }

    private List<Crumb> breadcrumbs(AuthUser user, Folder folder) {
        LinkedList<Crumb> crumbs = new LinkedList<>();
        Folder cur = folder;
        int guard = 0;
        while (cur != null && guard++ < 100) {
            crumbs.addFirst(new Crumb(cur.getId(), cur.getName()));
            cur = cur.getParentId() == null ? null : folders.findByIdAndTenantId(cur.getParentId(), user.tenantId()).orElse(null);
        }
        return crumbs;
    }

    @Transactional(readOnly = true)
    public List<FileDto> recent(AuthUser user) {
        return mapper.toDtos(files.findRecent(user.tenantId(), PageRequest.of(0, 50)).getContent(), user.userId(), user.tenantId());
    }

    @Transactional(readOnly = true)
    public List<FileDto> starred(AuthUser user) {
        List<FileEntity> list = files.findStarred(user.userId()).stream()
                .filter(f -> f.getTenantId().equals(user.tenantId())
                        || permissions.findByFileIdAndPrincipalId(f.getId(), user.userId()).isPresent())
                .toList();
        return mapper.toDtos(list, user.userId(), user.tenantId());
    }

    @Transactional(readOnly = true)
    public List<FileDto> sharedWithMe(AuthUser user) {
        return mapper.toDtos(files.findSharedWith(user.userId()), user.userId(), user.tenantId());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> search(AuthUser user, String q) {
        String term = q == null ? "" : q.strip();
        if (term.length() < 1) return Map.of("folders", List.of(), "files", List.of());
        List<FolderDto> fs = folders.findByTenantIdAndDeletedAtIsNullAndNameContainingIgnoreCaseOrderByNameAsc(user.tenantId(), term)
                .stream().limit(50).map(FileMapper::toDto).toList();
        List<FileEntity> hits = files.findByTenantIdAndDeletedAtIsNullAndNameContainingIgnoreCase(user.tenantId(), term,
                PageRequest.of(0, 100, Sort.by("name"))).getContent();
        return Map.of("folders", fs, "files", mapper.toDtos(hits, user.userId(), user.tenantId()));
    }

    @Transactional(readOnly = true)
    public TrashListing trash(AuthUser user) {
        List<Folder> trashedFolders = folders.findByTenantIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(user.tenantId());
        Set<UUID> trashedIds = new HashSet<>();
        trashedFolders.forEach(f -> trashedIds.add(f.getId()));
        // Show only top-level trashed items: children of a trashed folder are restored with it.
        List<FolderDto> topFolders = trashedFolders.stream()
                .filter(f -> f.getParentId() == null || !trashedIds.contains(f.getParentId()))
                .map(FileMapper::toDto).toList();
        List<FileEntity> topFiles = files.findByTenantIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(user.tenantId()).stream()
                .filter(f -> f.getFolderId() == null || !trashedIds.contains(f.getFolderId())).toList();
        return new TrashListing(topFolders, mapper.toDtos(topFiles, user.userId(), user.tenantId()),
                entitlements.currentPlan(user.tenantId()).getTrashDays());
    }

    // ------------------------------------------------------------------ folders

    @Transactional
    public FolderDto createFolder(AuthUser user, CreateFolderRequest req) {
        if (!user.canWrite()) throw ApiException.forbidden("Your role in this workspace is read-only");
        if (req.parentId() != null) access.liveFolder(user, req.parentId(), Level.WRITE);
        String name = FileNames.sanitize(req.name());
        ensureFolderNameFree(user.tenantId(), req.parentId(), name);
        Folder f = new Folder();
        f.setTenantId(user.tenantId());
        f.setParentId(req.parentId());
        f.setName(name);
        f.setCreatedBy(user.userId());
        folders.save(f);
        audit.record(user.tenantId(), user.userId(), "FOLDER_CREATED", "FOLDER", f.getId(), name);
        return FileMapper.toDto(f);
    }

    @Transactional
    public FolderDto updateFolder(AuthUser user, UUID id, UpdateFolderRequest req) {
        Folder f = access.liveFolder(user, id, Level.WRITE);
        checkVersion(req.version(), f.getVersion());
        UUID targetParent = f.getParentId();
        if (Boolean.TRUE.equals(req.move())) {
            targetParent = req.parentId();
            if (targetParent != null) {
                access.liveFolder(user, targetParent, Level.WRITE);
                if (isSelfOrDescendant(user.tenantId(), targetParent, f.getId())) {
                    throw ApiException.badRequest("INVALID_MOVE", "A folder can't be moved into itself");
                }
            }
        }
        String name = req.name() == null ? f.getName() : FileNames.sanitize(req.name());
        boolean changed = !Objects.equals(targetParent, f.getParentId()) || !name.equalsIgnoreCase(f.getName());
        if (changed) ensureFolderNameFree(user.tenantId(), targetParent, name);
        if (!Objects.equals(targetParent, f.getParentId())) {
            audit.record(user.tenantId(), user.userId(), "FOLDER_MOVED", "FOLDER", f.getId(), String.valueOf(targetParent));
        }
        if (!name.equals(f.getName())) {
            audit.record(user.tenantId(), user.userId(), "FOLDER_RENAMED", "FOLDER", f.getId(), f.getName() + " -> " + name);
        }
        f.setParentId(targetParent);
        f.setName(name);
        f.setUpdatedAt(Instant.now());
        folders.saveAndFlush(f);
        return FileMapper.toDto(f);
    }

    /** Soft delete: the folder subtree moves to Trash with one shared timestamp so it can be restored together. */
    @Transactional
    public void trashFolder(AuthUser user, UUID id) {
        Folder f = access.liveFolder(user, id, Level.WRITE);
        Timestamp now = Timestamp.from(Instant.now());
        String subtree = subtreeCte();
        jdbc.update(subtree + "UPDATE folders SET deleted_at = ? WHERE id IN (SELECT id FROM sub) AND deleted_at IS NULL",
                f.getId(), user.tenantId(), now);
        jdbc.update(subtree + "UPDATE files SET deleted_at = ? WHERE tenant_id = ? AND folder_id IN (SELECT id FROM sub) AND deleted_at IS NULL",
                f.getId(), user.tenantId(), now, user.tenantId());
        audit.record(user.tenantId(), user.userId(), "FOLDER_TRASHED", "FOLDER", f.getId(), f.getName());
    }

    @Transactional
    public void restoreFolder(AuthUser user, UUID id) {
        Folder f = access.folder(user, id, Level.WRITE);
        if (f.getDeletedAt() == null) return;
        Timestamp at = Timestamp.from(f.getDeletedAt());
        String subtree = subtreeCte();
        jdbc.update(subtree + "UPDATE folders SET deleted_at = NULL WHERE id IN (SELECT id FROM sub) AND deleted_at = ?",
                f.getId(), user.tenantId(), at);
        jdbc.update(subtree + "UPDATE files SET deleted_at = NULL WHERE tenant_id = ? AND folder_id IN (SELECT id FROM sub) AND deleted_at = ?",
                f.getId(), user.tenantId(), user.tenantId(), at);
        // If the original parent is gone or trashed, restore to the root.
        Folder reloaded = folders.findById(f.getId()).orElseThrow();
        if (reloaded.getParentId() != null && folders.findByIdAndTenantId(reloaded.getParentId(), user.tenantId())
                .map(p -> p.getDeletedAt() != null).orElse(true)) {
            jdbc.update("UPDATE folders SET parent_id = NULL WHERE id = ?", f.getId());
        }
        audit.record(user.tenantId(), user.userId(), "FOLDER_RESTORED", "FOLDER", f.getId(), f.getName());
    }

    @Transactional
    public void purgeFolder(AuthUser user, UUID id) {
        Folder f = access.folder(user, id, Level.WRITE);
        if (f.getDeletedAt() == null) throw ApiException.badRequest("NOT_IN_TRASH", "Move the folder to Trash first");
        purgeFolderTree(f.getTenantId(), f.getId());
        audit.record(user.tenantId(), user.userId(), "FOLDER_PURGED", "FOLDER", f.getId(), f.getName());
    }

    /** Deletes stored objects first, then metadata (never metadata before the object deletion is confirmed). */
    @Transactional
    public void purgeFolderTree(UUID tenantId, UUID folderId) {
        String subtree = subtreeCte();
        List<UUID> fileIds = jdbc.queryForList(subtree + "SELECT f.id FROM files f WHERE f.tenant_id = ? AND f.folder_id IN (SELECT id FROM sub)",
                UUID.class, folderId, tenantId, tenantId);
        for (UUID fid : fileIds) files.findById(fid).ifPresent(this::purgeFileInternal);
        jdbc.update(subtree + "DELETE FROM folders WHERE id IN (SELECT id FROM sub)", folderId, tenantId);
    }

    // ------------------------------------------------------------------ files

    @Transactional
    public FileDto getFile(AuthUser user, UUID id) {
        var a = access.file(user, id, Level.READ);
        if (a.file().getDeletedAt() != null && !a.member()) throw ApiException.notFound("File");
        return mapper.toDto(a.file(), user.userId(), user.tenantId());
    }

    @Transactional
    public FileDto updateFile(AuthUser user, UUID id, UpdateFileRequest req) {
        boolean structural = req.name() != null || Boolean.TRUE.equals(req.move());
        var a = access.file(user, id, structural ? Level.WRITE : Level.READ);
        FileEntity f = a.file();
        if (f.getDeletedAt() != null) throw ApiException.badRequest("IN_TRASH", "Restore the file first");
        checkVersion(req.version(), f.getVersion());
        if (Boolean.TRUE.equals(req.move())) {
            if (!a.member()) throw ApiException.forbidden("Only workspace members can move files");
            if (req.folderId() != null) access.liveFolder(user, req.folderId(), Level.WRITE);
            if (!Objects.equals(req.folderId(), f.getFolderId())) {
                ensureFileNameFree(f.getTenantId(), req.folderId(), req.name() == null ? f.getName() : FileNames.sanitize(req.name()), f.getId());
                audit.record(f.getTenantId(), user.userId(), "FILE_MOVED", "FILE", f.getId(), String.valueOf(req.folderId()));
                f.setFolderId(req.folderId());
                f.setUpdatedAt(Instant.now());
            }
        }
        if (req.name() != null) {
            String name = FileNames.sanitize(req.name());
            if (!name.equals(f.getName())) {
                ensureFileNameFree(f.getTenantId(), f.getFolderId(), name, f.getId());
                audit.record(f.getTenantId(), user.userId(), "FILE_RENAMED", "FILE", f.getId(), f.getName() + " -> " + name);
                f.setName(name);
                f.setUpdatedAt(Instant.now());
            }
        }
        if (req.starred() != null) {
            FileStar.Key key = new FileStar.Key(user.userId(), f.getId());
            if (req.starred() && !stars.existsById(key)) stars.save(new FileStar(user.userId(), f.getId()));
            if (!req.starred()) stars.deleteById(key);
        }
        files.saveAndFlush(f);
        return mapper.toDto(f, user.userId(), user.tenantId());
    }

    @Transactional
    public void trashFile(AuthUser user, UUID id) {
        FileEntity f = access.ownedFile(user, id, Level.WRITE);
        if (f.getDeletedAt() != null) return;
        f.setDeletedAt(Instant.now());
        audit.record(user.tenantId(), user.userId(), "FILE_TRASHED", "FILE", f.getId(), f.getName());
    }

    @Transactional
    public FileDto restoreFile(AuthUser user, UUID id) {
        FileEntity f = access.ownedFile(user, id, Level.WRITE);
        if (f.getDeletedAt() == null) return mapper.toDto(f, user.userId(), user.tenantId());
        if (f.getFolderId() != null && folders.findByIdAndTenantId(f.getFolderId(), user.tenantId())
                .map(p -> p.getDeletedAt() != null).orElse(true)) {
            f.setFolderId(null);
        }
        if (nameTaken(f.getTenantId(), f.getFolderId(), f.getName(), f.getId())) {
            f.setName(restoredName(f.getName()));
        }
        f.setDeletedAt(null);
        audit.record(user.tenantId(), user.userId(), "FILE_RESTORED", "FILE", f.getId(), f.getName());
        return mapper.toDto(f, user.userId(), user.tenantId());
    }

    @Transactional
    public void purgeFile(AuthUser user, UUID id) {
        FileEntity f = access.ownedFile(user, id, Level.WRITE);
        if (f.getDeletedAt() == null) throw ApiException.badRequest("NOT_IN_TRASH", "Move the file to Trash first");
        purgeFileInternal(f);
        audit.record(user.tenantId(), user.userId(), "FILE_PURGED", "FILE", f.getId(), f.getName());
    }

    @Transactional
    public int emptyTrash(AuthUser user) {
        if (!user.canWrite()) throw ApiException.forbidden("Your role in this workspace is read-only");
        TrashListing t = trash(user);
        t.folders().forEach(f -> purgeFolderTree(user.tenantId(), f.id()));
        t.files().forEach(f -> files.findById(f.id()).ifPresent(this::purgeFileInternal));
        audit.record(user.tenantId(), user.userId(), "TRASH_EMPTIED", "TENANT", user.tenantId(),
                (t.folders().size() + t.files().size()) + " items");
        return t.folders().size() + t.files().size();
    }

    /** Permanent deletion of a file, all retained versions and all sharing metadata. */
    @Transactional
    public void purgeFileInternal(FileEntity f) {
        List<FileVersion> vs = versions.findByFileIdOrderByCreatedAtDesc(f.getId());
        long bytes = f.getSizeBytes();
        storage.delete(f.getObjectKey());
        for (FileVersion v : vs) {
            storage.delete(v.getObjectKey());
            bytes += v.getSizeBytes();
        }
        quota.free(f.getTenantId(), f.getId(), bytes, 1, "PURGE", f.getId());
        stars.deleteByFileId(f.getId());
        links.deleteByFileId(f.getId());
        permissions.deleteByFileId(f.getId());
        versions.deleteAll(vs);
        files.delete(f);
        files.flush();
    }

    // ------------------------------------------------------------------ versions

    @Transactional(readOnly = true)
    public List<VersionDto> versions(AuthUser user, UUID fileId) {
        var a = access.file(user, fileId, Level.READ);
        Map<UUID, String> names = new HashMap<>();
        return versions.findByFileIdOrderByCreatedAtDesc(a.file().getId()).stream()
                .map(v -> new VersionDto(v.getId(), v.getSizeBytes(), v.getMimeType(), v.getCreatedAt(),
                        v.getCreatedBy() == null ? null : names.computeIfAbsent(v.getCreatedBy(),
                                id -> users.findById(id).map(FileMapper::displayName).orElse(null))))
                .toList();
    }

    /** Swaps a retained version with the current content. Usage is unchanged; the restored content is re-scanned. */
    @Transactional
    public FileDto restoreVersion(AuthUser user, UUID fileId, UUID versionId) {
        FileEntity f = access.ownedFile(user, fileId, Level.WRITE);
        FileVersion v = versions.findById(versionId).filter(x -> x.getFileId().equals(f.getId()))
                .orElseThrow(() -> ApiException.notFound("Version"));
        String key = f.getObjectKey(); long size = f.getSizeBytes(); String sum = f.getChecksumSha256(); String mime = f.getMimeType();
        f.setObjectKey(v.getObjectKey());
        f.setSizeBytes(v.getSizeBytes());
        f.setChecksumSha256(v.getChecksumSha256());
        f.setMimeType(v.getMimeType());
        f.setScanStatus("PENDING");
        f.setUpdatedAt(Instant.now());
        v.setObjectKey(key);
        v.setSizeBytes(size);
        v.setChecksumSha256(sum);
        v.setMimeType(mime);
        v.setCreatedAt(Instant.now());
        v.setCreatedBy(user.userId());
        // object_key is UNIQUE: park the version key before swapping.
        String parked = "swap-" + UUID.randomUUID();
        jdbc.update("UPDATE file_versions SET object_key = ? WHERE id = ?", parked, v.getId());
        files.saveAndFlush(f);
        versions.saveAndFlush(v);
        audit.record(user.tenantId(), user.userId(), "FILE_VERSION_RESTORED", "FILE", f.getId(), versionId.toString());
        return mapper.toDto(f, user.userId(), user.tenantId());
    }

    // ------------------------------------------------------------------ helpers

    private static String subtreeCte() {
        return "WITH RECURSIVE sub AS (SELECT id FROM folders WHERE id = ? AND tenant_id = ? "
                + "UNION ALL SELECT c.id FROM folders c JOIN sub s ON c.parent_id = s.id) ";
    }

    private boolean isSelfOrDescendant(UUID tenantId, UUID candidate, UUID folderId) {
        Integer n = jdbc.queryForObject(subtreeCte() + "SELECT COUNT(*) FROM sub WHERE id = ?", Integer.class,
                folderId, tenantId, candidate);
        return n != null && n > 0;
    }

    private void ensureFolderNameFree(UUID tenantId, UUID parentId, String name) {
        boolean exists = parentId == null
                ? folders.existsByTenantIdAndParentIdIsNullAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, name)
                : folders.existsByTenantIdAndParentIdAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, parentId, name);
        if (exists) throw ApiException.conflict("NAME_CONFLICT", "A folder named \"" + name + "\" already exists here");
    }

    private boolean nameTaken(UUID tenantId, UUID folderId, String name, UUID exceptId) {
        Optional<FileEntity> other = folderId == null
                ? files.findFirstByTenantIdAndFolderIdIsNullAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, name)
                : files.findFirstByTenantIdAndFolderIdAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, folderId, name);
        return other.filter(o -> !o.getId().equals(exceptId)).isPresent();
    }

    private void ensureFileNameFree(UUID tenantId, UUID folderId, String name, UUID exceptId) {
        if (nameTaken(tenantId, folderId, name, exceptId)) {
            throw ApiException.conflict("NAME_CONFLICT", "A file named \"" + name + "\" already exists here");
        }
    }

    private static String restoredName(String name) {
        String ext = FileNames.extension(name);
        String base = ext.isEmpty() ? name : name.substring(0, name.length() - ext.length() - 1);
        return base + " (restored " + System.currentTimeMillis() % 100000 + ")" + (ext.isEmpty() ? "" : "." + ext);
    }

    private static void checkVersion(Long expected, long actual) {
        if (expected != null && expected != actual) {
            throw ApiException.conflict("CONCURRENT_MODIFICATION", "This item was changed by someone else. Refresh and try again.");
        }
    }
}
