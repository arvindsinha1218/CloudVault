package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "upload_sessions")
@Getter
@Setter
public class UploadSession extends BaseEntity {
    private UUID tenantId;
    private UUID userId;
    private UUID fileId;
    private UUID folderId;
    private String fileName;
    private String mimeType;
    private String objectKey;
    private long reservedBytes;
    private String checksumSha256;
    private UUID replacesFileId;
    private String status = "PENDING";
    private String idempotencyKey;
    private Instant createdAt = Instant.now();
    private Instant expiresAt;
}
