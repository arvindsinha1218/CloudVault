package com.cloudvault.domain;

import com.cloudvault.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "plans")
@Getter
@Setter
public class Plan extends BaseEntity {
    private String code;
    private String name;
    private String audience;
    private long pricePaise;
    private String billingPeriod;
    private long storageLimitBytes;
    private int maxUsers;
    private long maxFileBytes;
    private int maxShareLinks;
    private boolean passwordLinks;
    private int versionDays;
    private int trashDays;
    private boolean teamFolders;
    private String auditLogs;
    private boolean prioritySupport;
    private long monthlyDownloadBytes;
    private int sortOrder;
    private boolean customPricing;
    private boolean active;

    public boolean isFree() {
        return pricePaise == 0 && !customPricing;
    }
}
