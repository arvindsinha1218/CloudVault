package com.cloudvault.repo;

import com.cloudvault.domain.StorageUsage;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface StorageUsageRepository extends JpaRepository<StorageUsage, UUID> {
    /** SELECT ... FOR UPDATE on the tenant's usage row (blueprint §11). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from StorageUsage u where u.tenantId = :tenantId")
    Optional<StorageUsage> findForUpdate(@Param("tenantId") UUID tenantId);
}
