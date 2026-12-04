package com.cloudvault.repo;

import com.cloudvault.domain.SupportTicket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, UUID> {
    List<SupportTicket> findAllByOrderByCreatedAtDesc();

    List<SupportTicket> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
