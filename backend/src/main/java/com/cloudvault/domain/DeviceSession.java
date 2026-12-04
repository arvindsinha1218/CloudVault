package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "device_sessions")
@Getter
@Setter
public class DeviceSession extends BaseEntity {
    private UUID userId;
    private String refreshTokenHash;
    private String userAgent;
    private String ipAddress;
    private Instant createdAt = Instant.now();
    private Instant lastUsedAt = Instant.now();
    private Instant expiresAt;
    private Instant revokedAt;
}
