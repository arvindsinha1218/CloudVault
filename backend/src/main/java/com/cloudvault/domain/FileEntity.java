package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "files")
@Getter
@Setter
public class FileEntity extends BaseEntity {
    private UUID tenantId;
    private UUID folderId;
    private UUID ownerId;
    private String name;
    private String objectKey;
    private String mimeType;
    private long sizeBytes;
    private String checksumSha256;
    private String status = "ACTIVE";
    private String scanStatus = "PENDING";
    private Instant lastAccessedAt;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
    private Instant deletedAt;
    @Version
    private long version;
}
