package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "tenants")
@Getter
@Setter
public class Tenant extends BaseEntity {
    private String name;
    private String tenantType;
    private String status = "ACTIVE";
    private Instant createdAt = Instant.now();
}
