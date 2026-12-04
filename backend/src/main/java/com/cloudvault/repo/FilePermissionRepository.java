package com.cloudvault.repo;

import com.cloudvault.domain.FilePermission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FilePermissionRepository extends JpaRepository<FilePermission, UUID> {
    List<FilePermission> findByFileIdOrderByCreatedAtAsc(UUID fileId);

    Optional<FilePermission> findByFileIdAndPrincipalId(UUID fileId, UUID principalId);

    List<FilePermission> findByPrincipalIdAndFileIdIn(UUID principalId, Collection<UUID> fileIds);

    @Query("select distinct p.fileId from FilePermission p where p.fileId in :fileIds")
    List<UUID> sharedFileIds(@Param("fileIds") Collection<UUID> fileIds);

    @Modifying
    @Query("delete from FilePermission p where p.fileId = :fileId")
    void deleteByFileId(@Param("fileId") UUID fileId);
}
