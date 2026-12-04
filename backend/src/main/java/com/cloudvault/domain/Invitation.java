package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "invitations")
@Getter
@Setter
public class Invitation extends BaseEntity {
    private UUID tenantId;
    private String email;
    private String role;
    private UUID invitedBy;
    private String status = "PENDING";
    private Instant createdAt = Instant.now();
    private Instant expiresAt;
}
