package com.cloudvault.repo;

import com.cloudvault.domain.SubscriptionEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SubscriptionEventRepository extends JpaRepository<SubscriptionEvent, UUID> {
    List<SubscriptionEvent> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
