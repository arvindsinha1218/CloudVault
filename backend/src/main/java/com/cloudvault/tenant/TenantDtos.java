package com.cloudvault.tenant;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class TenantDtos {
    private TenantDtos() {}

    public record TenantDto(UUID id, String name, String type, String role, String status, String planCode, String planName) {}

    public record CreateTenantRequest(@NotBlank @Size(max = 200) String name) {}

    public record RenameTenantRequest(@NotBlank @Size(max = 200) String name) {}

    public record InviteRequest(@NotBlank @Email String email,
                                @NotBlank @Pattern(regexp = "ADMIN|MEMBER|VIEWER") String role) {}

    public record RoleRequest(@NotBlank @Pattern(regexp = "ADMIN|MEMBER|VIEWER") String role) {}

    public record MemberDto(UUID userId, String email, String fullName, String role, String status, Instant joinedAt) {}

    public record InvitationDto(UUID id, UUID tenantId, String tenantName, String email, String role,
                                String invitedBy, Instant createdAt, Instant expiresAt) {}
}
