package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "file_versions")
@Getter
@Setter
public class FileVersion extends BaseEntity {
    private UUID tenantId;
    private UUID fileId;
    private String objectKey;
    private long sizeBytes;
    private String checksumSha256;
    private String mimeType;
    private UUID createdBy;
    private Instant createdAt = Instant.now();
}
