package com.cloudvault.repo;

import com.cloudvault.domain.SharedLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SharedLinkRepository extends JpaRepository<SharedLink, UUID> {
    Optional<SharedLink> findByTokenHash(String tokenHash);

    List<SharedLink> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<SharedLink> findByFileIdOrderByCreatedAtDesc(UUID fileId);

    @Query("select count(l) from SharedLink l where l.tenantId = :tenantId and l.revokedAt is null "
            + "and (l.expiresAt is null or l.expiresAt > :now)")
    long countActive(@Param("tenantId") UUID tenantId, @Param("now") Instant now);

    @Query("select distinct l.fileId from SharedLink l where l.fileId in :fileIds and l.revokedAt is null "
            + "and (l.expiresAt is null or l.expiresAt > :now)")
    List<UUID> activeFileIds(@Param("fileIds") Collection<UUID> fileIds, @Param("now") Instant now);

    /** Atomic download-limit enforcement. Returns 1 when a download slot was claimed. */
    @Modifying
    @Query("update SharedLink l set l.downloadCount = l.downloadCount + 1 where l.id = :id "
            + "and (l.maxDownloads is null or l.downloadCount < l.maxDownloads)")
    int claimDownload(@Param("id") UUID id);

    @Modifying
    @Query("delete from SharedLink l where l.fileId = :fileId")
    void deleteByFileId(@Param("fileId") UUID fileId);
}
