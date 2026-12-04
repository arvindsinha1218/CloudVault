package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "payment_webhook_events")
@Getter
@Setter
public class WebhookEvent extends BaseEntity {
    private String gateway;
    private String eventId;
    private String eventType;
    private String payload;
    private boolean processed;
    private Instant receivedAt = Instant.now();
}
