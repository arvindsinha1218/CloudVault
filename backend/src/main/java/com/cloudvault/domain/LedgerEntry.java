package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "storage_ledger")
@Getter
@Setter
public class LedgerEntry extends BaseEntity {
    private UUID tenantId;
    private UUID fileId;
    private String eventType;
    private long deltaBytes;
    private UUID referenceId;
    private Instant createdAt = Instant.now();
}
