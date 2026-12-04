package com.cloudvault.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "tenant_members")
@IdClass(TenantMember.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class TenantMember {
    @Id
    private UUID tenantId;
    @Id
    private UUID userId;
    private String role;
    private String status = "ACTIVE";
    private Instant joinedAt = Instant.now();

    public TenantMember(UUID tenantId, UUID userId, String role) {
        this.tenantId = tenantId;
        this.userId = userId;
        this.role = role;
    }

    public boolean canWrite() {
        return !"VIEWER".equals(role);
    }

    public boolean isAdmin() {
        return "OWNER".equals(role) || "ADMIN".equals(role);
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Key implements Serializable {
        private UUID tenantId;
        private UUID userId;

        public Key(UUID tenantId, UUID userId) {
            this.tenantId = tenantId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(k.tenantId, tenantId) && Objects.equals(k.userId, userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(tenantId, userId);
        }
    }
}
