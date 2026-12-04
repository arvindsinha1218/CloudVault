package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
public class User extends BaseEntity {
    private String email;
    private String passwordHash;
    private String fullName;
    private String status = "ACTIVE";
    private String platformRole = "USER";
    private boolean mfaEnabled;
    private String mfaSecret;
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> notificationPrefs = new HashMap<>(Map.of(
            "email", true, "shareActivity", true, "billing", true, "storageAlerts", true));
    private UUID defaultTenantId;
    private Instant createdAt = Instant.now();
}
