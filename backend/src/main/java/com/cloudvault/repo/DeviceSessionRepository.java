package com.cloudvault.repo;

import com.cloudvault.domain.DeviceSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceSessionRepository extends JpaRepository<DeviceSession, UUID> {
    Optional<DeviceSession> findByRefreshTokenHash(String hash);

    List<DeviceSession> findByUserIdAndRevokedAtIsNullOrderByLastUsedAtDesc(UUID userId);
}
