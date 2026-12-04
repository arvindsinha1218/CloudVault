package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "file_permissions")
@Getter
@Setter
public class FilePermission extends BaseEntity {
    private UUID tenantId;
    private UUID fileId;
    private UUID principalId;
    private String permission;   // VIEW | EDIT
    private UUID grantedBy;
    private Instant createdAt = Instant.now();
}
