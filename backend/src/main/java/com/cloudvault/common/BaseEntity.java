package com.cloudvault.common;

import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

import java.util.UUID;

/**
 * Entities get application-assigned UUIDs (so object keys can be derived before insert)
 * while still letting Spring Data issue a plain INSERT instead of merge.
 */
@MappedSuperclass
@Getter
@Setter
public abstract class BaseEntity implements Persistable<UUID> {
    @Id
    private UUID id = UUID.randomUUID();

    @Transient
    private boolean fresh = true;

    @Override
    public boolean isNew() {
        return fresh;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.fresh = false;
    }
}
