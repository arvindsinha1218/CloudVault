package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
public class AuditLog extends BaseEntity {
    private UUID tenantId;
    private UUID actorId;
    private String action;
    private String resourceType;
    private UUID resourceId;
    private String detail;
    private String ipAddress;
    private Instant createdAt = Instant.now();
}
