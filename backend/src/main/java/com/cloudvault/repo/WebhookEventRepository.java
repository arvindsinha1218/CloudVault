package com.cloudvault.repo;

import com.cloudvault.domain.WebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {
    boolean existsByGatewayAndEventId(String gateway, String eventId);
}
