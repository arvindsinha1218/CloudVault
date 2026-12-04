package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "support_tickets")
@Getter
@Setter
public class SupportTicket extends BaseEntity {
    private UUID tenantId;
    private UUID userId;
    private String subject;
    private String message;
    private String status = "OPEN";
    private Instant createdAt = Instant.now();
}
