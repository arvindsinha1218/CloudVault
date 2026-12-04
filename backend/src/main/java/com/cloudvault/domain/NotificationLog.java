package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_logs")
@Getter
@Setter
public class NotificationLog extends BaseEntity {
    private UUID userId;
    private String channel;
    private String recipient;
    private String subject;
    private String body;
    private Instant createdAt = Instant.now();
}
