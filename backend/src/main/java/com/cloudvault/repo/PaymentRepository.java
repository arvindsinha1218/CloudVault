package com.cloudvault.repo;

import com.cloudvault.domain.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findByGatewayOrderId(String orderId);

    Optional<Payment> findByTenantIdAndIdempotencyKey(UUID tenantId, String key);

    Page<Payment> findByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);

    Page<Payment> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
