package com.cloudvault.repo;

import com.cloudvault.domain.FileVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface FileVersionRepository extends JpaRepository<FileVersion, UUID> {
    List<FileVersion> findByFileIdOrderByCreatedAtDesc(UUID fileId);
}
