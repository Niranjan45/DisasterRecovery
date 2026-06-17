package com.drbackup.repository;

import com.drbackup.entity.BackupMetadata;
import com.drbackup.enums.BackupCategory;
import com.drbackup.enums.BackupStatus;
import com.drbackup.enums.BackupType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface BackupMetadataRepository extends JpaRepository<BackupMetadata, UUID> {

    Page<BackupMetadata> findAllByOrderByTimestampDesc(Pageable pageable);

    Page<BackupMetadata> findByStatusOrderByTimestampDesc(BackupStatus status, Pageable pageable);

    Page<BackupMetadata> findByTypeOrderByTimestampDesc(BackupType type, Pageable pageable);

    Page<BackupMetadata> findByCategoryOrderByTimestampDesc(BackupCategory category, Pageable pageable);

    Optional<BackupMetadata> findTopByStatusAndCategoryOrderByTimestampDesc(
            BackupStatus status, BackupCategory category);

    Optional<BackupMetadata> findTopByStatusAndTypeAndCategoryOrderByTimestampDesc(
            BackupStatus status, BackupType type, BackupCategory category);

    List<BackupMetadata> findByStatusAndRetentionExpiresAtBefore(
            BackupStatus status, LocalDateTime dateTime);

    @Query("SELECT b FROM BackupMetadata b WHERE b.status = :status ORDER BY b.timestamp DESC")
    List<BackupMetadata> findLatestCompleted(@Param("status") BackupStatus status, Pageable pageable);

    @Modifying
    @Query("UPDATE BackupMetadata b SET b.status = :status, b.errorMessage = :error WHERE b.id = :id")
    void updateStatusAndError(@Param("id") UUID id,
                              @Param("status") BackupStatus status,
                              @Param("error") String error);

    long countByStatus(BackupStatus status);

    @Query("SELECT SUM(b.sizeBytes) FROM BackupMetadata b WHERE b.status = 'COMPLETED'")
    Long sumSizeBytesCompleted();
}
