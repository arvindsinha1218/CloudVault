package com.cloudvault.repo;

import com.cloudvault.domain.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
    Optional<Subscription> findFirstByTenantIdAndStatusInOrderByCreatedAtDesc(UUID tenantId, Collection<String> statuses);

    List<Subscription> findByStatusAndCurrentPeriodEndBefore(String status, Instant before);

    List<Subscription> findByStatusAndGraceUntilBefore(String status, Instant before);

    List<Subscription> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
