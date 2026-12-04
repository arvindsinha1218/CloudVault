package com.cloudvault.repo;

import com.cloudvault.domain.TenantMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MemberRepository extends JpaRepository<TenantMember, TenantMember.Key> {
    List<TenantMember> findByUserIdAndStatus(UUID userId, String status);

    List<TenantMember> findByTenantIdAndStatus(UUID tenantId, String status);

    Optional<TenantMember> findByTenantIdAndUserId(UUID tenantId, UUID userId);

    long countByTenantIdAndStatus(UUID tenantId, String status);
}
