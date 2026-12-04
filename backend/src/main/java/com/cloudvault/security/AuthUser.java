package com.cloudvault.security;

import java.util.UUID;

/** Authenticated principal. tenantId is resolved server-side from a verified membership, never from the client. */
public record AuthUser(UUID userId, UUID tenantId, String email, String tenantRole, String platformRole, UUID sessionId) {
    public boolean canWrite() {
        return !"VIEWER".equals(tenantRole);
    }

    public boolean isTenantAdmin() {
        return "OWNER".equals(tenantRole) || "ADMIN".equals(tenantRole);
    }

    public boolean isPlatformAdmin() {
        return "ADMIN".equals(platformRole);
    }
}
