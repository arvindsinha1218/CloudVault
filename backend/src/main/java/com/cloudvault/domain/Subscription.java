package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Status: ACTIVE, GRACE_PERIOD, RESTRICTED, EXPIRED, ENDED (replaced by a plan change).
 * Checkout / payment-pending states are tracked on the payment record.
 */
@Entity
@Table(name = "subscriptions")
@Getter
@Setter
public class Subscription extends BaseEntity {
    private UUID tenantId;
    private UUID planId;
    private String status;
    private String gateway;
    private String gatewaySubscriptionId;
    private Instant startedAt = Instant.now();
    private Instant currentPeriodEnd;
    private Instant graceUntil;
    private boolean cancelAtPeriodEnd;
    private Instant createdAt = Instant.now();
}
