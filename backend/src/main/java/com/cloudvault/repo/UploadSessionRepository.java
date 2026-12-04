package com.cloudvault.repo;

import com.cloudvault.domain.UploadSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UploadSessionRepository extends JpaRepository<UploadSession, UUID> {
    Optional<UploadSession> findByIdAndTenantIdAndUserId(UUID id, UUID tenantId, UUID userId);

    Optional<UploadSession> findByTenantIdAndUserIdAndIdempotencyKey(UUID tenantId, UUID userId, String key);

    long countByUserIdAndStatusAndExpiresAtAfter(UUID userId, String status, Instant now);

    List<UploadSession> findTop100ByStatusAndExpiresAtBefore(String status, Instant before);
}
