package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "malware_scan_results")
@Getter
@Setter
public class ScanResult extends BaseEntity {
    private UUID tenantId;
    private UUID fileId;
    private String objectKey;
    private String verdict;
    private String engine;
    private String detail;
    private Instant scannedAt = Instant.now();
}
