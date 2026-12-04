package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "subscription_events")
@Getter
@Setter
public class SubscriptionEvent extends BaseEntity {
    private UUID tenantId;
    private UUID subscriptionId;
    private String fromStatus;
    private String toStatus;
    private String note;
    private Instant createdAt = Instant.now();
}
