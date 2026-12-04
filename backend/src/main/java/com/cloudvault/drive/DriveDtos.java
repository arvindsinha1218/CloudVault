package com.cloudvault.drive;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class DriveDtos {
    private DriveDtos() {}

    public record FileDto(UUID id, String name, String mimeType, long sizeBytes, UUID folderId, UUID ownerId,
                          String ownerName, Instant createdAt, Instant updatedAt, Instant lastAccessedAt,
                          String scanStatus, boolean starred, boolean shared, long version, Instant deletedAt,
                          String access, String workspaceName) {}

    public record FolderDto(UUID id, String name, UUID parentId, Instant createdAt, Instant updatedAt, long version,
                            Instant deletedAt) {}

    public record Crumb(UUID id, String name) {}

    public record FolderListing(FolderDto folder, List<Crumb> breadcrumbs, List<FolderDto> folders,
                                List<FileDto> files, long totalFiles, int page, int size) {}

    public record CreateFolderRequest(@NotBlank @Size(max = 255) String name, UUID parentId) {}

    /** move=true with parentId/folderId null moves to the root. version enables optimistic locking. */
    public record UpdateFolderRequest(@Size(max = 255) String name, Boolean move, UUID parentId, Long version) {}

    public record UpdateFileRequest(@Size(max = 500) String name, Boolean move, UUID folderId, Boolean starred, Long version) {}

    public record TrashListing(List<FolderDto> folders, List<FileDto> files, int retentionDays) {}

    public record VersionDto(UUID id, long sizeBytes, String mimeType, Instant createdAt, String createdBy) {}

    public record DownloadRequest(@Pattern(regexp = "attachment|inline") String disposition) {}

    public record DownloadUrl(String url, Instant expiresAt, String disposition) {}

    public record InitiateUploadRequest(@NotBlank @Size(max = 500) String fileName, @Size(max = 255) String mimeType,
                                        @Positive long sizeBytes, UUID folderId,
                                        @Pattern(regexp = "^[a-fA-F0-9]{64}$") String checksumSha256) {}

    public record InitiateUploadResponse(UUID uploadId, UUID fileId, String uploadMode, String uploadUrl, String method,
                                         Map<String, String> headers, Instant expiresAt, boolean newVersion) {}
}
