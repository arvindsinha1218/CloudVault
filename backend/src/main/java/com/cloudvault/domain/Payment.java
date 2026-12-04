package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
@Getter
@Setter
public class Payment extends BaseEntity {
    private UUID tenantId;
    private UUID subscriptionId;
    private UUID planId;
    private String gateway;
    private String gatewayOrderId;
    private String gatewayPaymentId;
    private long amountPaise;
    private String currency = "INR";
    private String status;          // PENDING, PAID, FAILED, REFUNDED
    private String idempotencyKey;
    private String invoiceNumber;
    private Instant createdAt = Instant.now();
    private Instant paidAt;
}
