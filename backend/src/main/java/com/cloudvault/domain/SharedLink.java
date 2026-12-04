package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shared_links")
@Getter
@Setter
public class SharedLink extends BaseEntity {
    private UUID tenantId;
    private UUID fileId;
    private UUID createdBy;
    private String tokenHash;
    private Instant expiresAt;
    private String passwordHash;
    private Integer maxDownloads;
    private int downloadCount;
    private Instant createdAt = Instant.now();
    private Instant revokedAt;
}
