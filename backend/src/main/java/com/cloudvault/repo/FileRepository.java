package com.cloudvault.repo;

import com.cloudvault.domain.FileEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FileRepository extends JpaRepository<FileEntity, UUID> {
    Optional<FileEntity> findByIdAndTenantId(UUID id, UUID tenantId);

    Page<FileEntity> findByTenantIdAndFolderIdIsNullAndDeletedAtIsNull(UUID tenantId, Pageable pageable);

    Page<FileEntity> findByTenantIdAndFolderIdAndDeletedAtIsNull(UUID tenantId, UUID folderId, Pageable pageable);

    Optional<FileEntity> findFirstByTenantIdAndFolderIdIsNullAndNameIgnoreCaseAndDeletedAtIsNull(UUID tenantId, String name);

    Optional<FileEntity> findFirstByTenantIdAndFolderIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID tenantId, UUID folderId, String name);

    @Query("select f from FileEntity f where f.tenantId = :tenantId and f.deletedAt is null "
            + "order by coalesce(f.lastAccessedAt, f.updatedAt) desc")
    Page<FileEntity> findRecent(@Param("tenantId") UUID tenantId, Pageable pageable);

    @Query("select f from FileEntity f, FileStar s where s.fileId = f.id and s.userId = :userId "
            + "and f.deletedAt is null order by s.createdAt desc")
    List<FileEntity> findStarred(@Param("userId") UUID userId);

    @Query("select f from FileEntity f, FilePermission p where p.fileId = f.id and p.principalId = :userId "
            + "and f.deletedAt is null order by p.createdAt desc")
    List<FileEntity> findSharedWith(@Param("userId") UUID userId);

    List<FileEntity> findByTenantIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(UUID tenantId);

    Page<FileEntity> findByTenantIdAndDeletedAtIsNullAndNameContainingIgnoreCase(UUID tenantId, String q, Pageable pageable);
}
