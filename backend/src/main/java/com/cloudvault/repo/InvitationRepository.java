package com.cloudvault.repo;

import com.cloudvault.domain.Invitation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface InvitationRepository extends JpaRepository<Invitation, UUID> {
    List<Invitation> findByEmailIgnoreCaseAndStatus(String email, String status);

    List<Invitation> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String status);

    boolean existsByTenantIdAndEmailIgnoreCaseAndStatus(UUID tenantId, String email, String status);

    long countByTenantIdAndStatus(UUID tenantId, String status);
}
