package com.cloudvault.repo;

import com.cloudvault.domain.Folder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FolderRepository extends JpaRepository<Folder, UUID> {
    Optional<Folder> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Folder> findByTenantIdAndParentIdIsNullAndDeletedAtIsNullOrderByNameAsc(UUID tenantId);

    List<Folder> findByTenantIdAndParentIdAndDeletedAtIsNullOrderByNameAsc(UUID tenantId, UUID parentId);

    boolean existsByTenantIdAndParentIdIsNullAndNameIgnoreCaseAndDeletedAtIsNull(UUID tenantId, String name);

    boolean existsByTenantIdAndParentIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID tenantId, UUID parentId, String name);

    List<Folder> findByTenantIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(UUID tenantId);

    List<Folder> findByTenantIdAndDeletedAtIsNullAndNameContainingIgnoreCaseOrderByNameAsc(UUID tenantId, String q);
}
