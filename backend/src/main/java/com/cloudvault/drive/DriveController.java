package com.cloudvault.drive;

import com.cloudvault.drive.DriveDtos.*;
import com.cloudvault.security.CurrentUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DriveController {
    private final DriveService drive;
    private final UploadService uploads;
    private final DownloadService downloads;

    @GetMapping("/drive/files")
    public FolderListing list(@RequestParam(required = false) UUID folderId,
                              @RequestParam(defaultValue = "name") String sort,
                              @RequestParam(defaultValue = "asc") String dir,
                              @RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "100") int size) {
        return drive.list(CurrentUser.get(), folderId, sort, dir, page, size);
    }

    @GetMapping("/drive/recent")
    public List<FileDto> recent() {
        return drive.recent(CurrentUser.get());
    }

    @GetMapping("/drive/starred")
    public List<FileDto> starred() {
        return drive.starred(CurrentUser.get());
    }

    @GetMapping("/drive/shared-with-me")
    public List<FileDto> sharedWithMe() {
        return drive.sharedWithMe(CurrentUser.get());
    }

    @GetMapping("/drive/search")
    public Map<String, Object> search(@RequestParam String q) {
        return drive.search(CurrentUser.get(), q);
    }

    @GetMapping("/drive/trash")
    public TrashListing trash() {
        return drive.trash(CurrentUser.get());
    }

    @PostMapping("/drive/trash/empty")
    public Map<String, Integer> emptyTrash() {
        return Map.of("purged", drive.emptyTrash(CurrentUser.get()));
    }

    @PostMapping("/drive/folders")
    public FolderDto createFolder(@Valid @RequestBody CreateFolderRequest req) {
        return drive.createFolder(CurrentUser.get(), req);
    }

    @PatchMapping("/drive/folders/{id}")
    public FolderDto updateFolder(@PathVariable UUID id, @Valid @RequestBody UpdateFolderRequest req) {
        return drive.updateFolder(CurrentUser.get(), id, req);
    }

    @DeleteMapping("/drive/folders/{id}")
    public void deleteFolder(@PathVariable UUID id) {
        drive.trashFolder(CurrentUser.get(), id);
    }

    @PostMapping("/drive/folders/{id}/restore")
    public void restoreFolder(@PathVariable UUID id) {
        drive.restoreFolder(CurrentUser.get(), id);
    }

    @DeleteMapping("/drive/folders/{id}/permanent")
    public void purgeFolder(@PathVariable UUID id) {
        drive.purgeFolder(CurrentUser.get(), id);
    }

    @GetMapping("/files/{id}")
    public FileDto file(@PathVariable UUID id) {
        return drive.getFile(CurrentUser.get(), id);
    }

    @PatchMapping("/files/{id}")
    public FileDto updateFile(@PathVariable UUID id, @Valid @RequestBody UpdateFileRequest req) {
        return drive.updateFile(CurrentUser.get(), id, req);
    }

    @DeleteMapping("/files/{id}")
    public void trashFile(@PathVariable UUID id) {
        drive.trashFile(CurrentUser.get(), id);
    }

    @PostMapping("/files/{id}/restore")
    public FileDto restoreFile(@PathVariable UUID id) {
        return drive.restoreFile(CurrentUser.get(), id);
    }

    @DeleteMapping("/files/{id}/permanent")
    public void purgeFile(@PathVariable UUID id) {
        drive.purgeFile(CurrentUser.get(), id);
    }

    @GetMapping("/files/{id}/versions")
    public List<VersionDto> versions(@PathVariable UUID id) {
        return drive.versions(CurrentUser.get(), id);
    }

    @PostMapping("/files/{id}/versions/{versionId}/restore")
    public FileDto restoreVersion(@PathVariable UUID id, @PathVariable UUID versionId) {
        return drive.restoreVersion(CurrentUser.get(), id, versionId);
    }

    @PostMapping("/files/{id}/download-url")
    public DownloadUrl downloadUrl(@PathVariable UUID id, @Valid @RequestBody(required = false) DownloadRequest req) {
        return downloads.forMember(CurrentUser.get(), id, req == null ? null : req.disposition());
    }

    @PostMapping("/uploads/initiate")
    public InitiateUploadResponse initiate(@Valid @RequestBody InitiateUploadRequest req,
                                           @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return uploads.initiate(CurrentUser.get(), req, key);
    }

    @PostMapping("/uploads/{id}/complete")
    public FileDto complete(@PathVariable UUID id) {
        return uploads.complete(CurrentUser.get(), id);
    }

    @PostMapping("/uploads/{id}/abort")
    public void abort(@PathVariable UUID id) {
        uploads.abort(CurrentUser.get(), id);
    }
}
