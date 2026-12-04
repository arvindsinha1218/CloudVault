package com.cloudvault.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "storage_usage")
@Getter
@Setter
@NoArgsConstructor
public class StorageUsage {
    @Id
    private UUID tenantId;
    private long usedBytes;
    private long reservedBytes;
    private long fileCount;
    private long downloadedBytesMonth;
    private String downloadMonth;
    private Instant updatedAt = Instant.now();

    public StorageUsage(UUID tenantId) {
        this.tenantId = tenantId;
    }
}
