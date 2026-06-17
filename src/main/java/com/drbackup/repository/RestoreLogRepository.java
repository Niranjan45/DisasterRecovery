package com.drbackup.repository;

import com.drbackup.entity.RestoreLog;
import com.drbackup.enums.RestoreStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RestoreLogRepository extends JpaRepository<RestoreLog, UUID> {

    Page<RestoreLog> findAllByOrderByStartedAtDesc(Pageable pageable);

    Page<RestoreLog> findByStatusOrderByStartedAtDesc(RestoreStatus status, Pageable pageable);

    List<RestoreLog> findByBackupMetadataIdOrderByStartedAtDesc(UUID backupId);

    long countByStatus(RestoreStatus status);
}
