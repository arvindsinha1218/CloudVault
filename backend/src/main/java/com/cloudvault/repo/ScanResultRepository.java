package com.cloudvault.repo;

import com.cloudvault.domain.ScanResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ScanResultRepository extends JpaRepository<ScanResult, UUID> {
}
