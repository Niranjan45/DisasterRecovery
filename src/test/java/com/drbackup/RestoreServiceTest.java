package com.drbackup;

import com.drbackup.config.BackupProperties;
import com.drbackup.dto.RestoreRequest;
import com.drbackup.dto.RestoreResponse;
import com.drbackup.entity.BackupMetadata;
import com.drbackup.entity.RestoreLog;
import com.drbackup.enums.*;
import com.drbackup.exception.ResourceNotFoundException;
import com.drbackup.exception.ValidationException;
import com.drbackup.repository.BackupMetadataRepository;
import com.drbackup.repository.RestoreLogRepository;
import com.drbackup.service.NotificationService;
import com.drbackup.service.S3StorageService;
import com.drbackup.service.impl.RestoreServiceImpl;
import com.drbackup.util.ChecksumUtil;
import com.drbackup.util.CompressionUtil;
import com.drbackup.util.EncryptionUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("RestoreService Unit Tests")
class RestoreServiceTest {

    @Mock private BackupMetadataRepository backupRepo;
    @Mock private RestoreLogRepository restoreLogRepo;
    @Mock private BackupProperties backupProperties;
    @Mock private S3StorageService s3Service;
    @Mock private ChecksumUtil checksumUtil;
    @Mock private CompressionUtil compressionUtil;
    @Mock private EncryptionUtil encryptionUtil;
    @Mock private NotificationService notificationService;

    @InjectMocks
    private RestoreServiceImpl restoreService;

    private BackupMetadata completedBackup;
    private RestoreLog sampleRestoreLog;
    private UUID backupId;
    private UUID restoreId;

    @BeforeEach
    void setUp() {
        backupId = UUID.randomUUID();
        restoreId = UUID.randomUUID();

        completedBackup = BackupMetadata.builder()
                .id(backupId)
                .type(BackupType.FULL)
                .category(BackupCategory.DATABASE)
                .status(BackupStatus.COMPLETED)
                .location("s3://dr-backup-primary/backups/full/test.enc")
                .checksum("validchecksum123")
                .compressed(true)
                .encrypted(true)
                .build();

        sampleRestoreLog = RestoreLog.builder()
                .id(restoreId)
                .backupMetadata(completedBackup)
                .status(RestoreStatus.COMPLETED)
                .restoreType(RestoreType.FULL)
                .startedAt(LocalDateTime.now().minusMinutes(5))
                .completedAt(LocalDateTime.now())
                .durationMs(300000L)
                .restoredBy("admin")
                .checksumValidated(true)
                .build();
    }

    // ── restoreFromBackup validation ───────────────────────────

    @Test
    @DisplayName("restoreFromBackup: throws when backup not found")
    void restoreFromBackup_BackupNotFound() {
        when(backupRepo.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restoreService.restoreFromBackup(
                UUID.randomUUID(),
                RestoreRequest.builder().restoreType(RestoreType.FULL).build()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Backup not found");
    }

    @Test
    @DisplayName("restoreFromBackup: throws when backup is not COMPLETED")
    void restoreFromBackup_BackupNotCompleted() {
        completedBackup.setStatus(BackupStatus.FAILED);
        when(backupRepo.findById(backupId)).thenReturn(Optional.of(completedBackup));

        assertThatThrownBy(() -> restoreService.restoreFromBackup(
                backupId,
                RestoreRequest.builder().restoreType(RestoreType.FULL).build()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("not COMPLETED");
    }

    @Test
    @DisplayName("restoreFromBackup: throws on PARTIAL restore without tables")
    void restoreFromBackup_PartialMissingTables() {
        when(backupRepo.findById(backupId)).thenReturn(Optional.of(completedBackup));

        assertThatThrownBy(() -> restoreService.restoreFromBackup(
                backupId,
                RestoreRequest.builder()
                        .restoreType(RestoreType.PARTIAL)
                        .tables(List.of()) // empty tables
                        .build()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("tables[]");
    }

    @Test
    @DisplayName("restoreFromBackup: accepts PARTIAL restore with tables")
    void restoreFromBackup_PartialWithTables_Accepted() {
        when(backupRepo.findById(backupId)).thenReturn(Optional.of(completedBackup));
        when(restoreLogRepo.save(any())).thenReturn(sampleRestoreLog);

        // Validation should pass (actual restore is async, may fail due to mocks)
        assertThatCode(() -> restoreService.restoreFromBackup(
                backupId,
                RestoreRequest.builder()
                        .restoreType(RestoreType.PARTIAL)
                        .tables(List.of("users", "orders"))
                        .build()))
                .doesNotThrowAnyException();
    }

    // ── getRestoreStatus ───────────────────────────────────────

    @Test
    @DisplayName("getRestoreStatus: returns response when log exists")
    void getRestoreStatus_Found() {
        when(restoreLogRepo.findById(restoreId)).thenReturn(Optional.of(sampleRestoreLog));

        RestoreResponse response = restoreService.getRestoreStatus(restoreId);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(restoreId);
        assertThat(response.getStatus()).isEqualTo(RestoreStatus.COMPLETED);
        assertThat(response.getBackupId()).isEqualTo(backupId);
        assertThat(response.isChecksumValidated()).isTrue();
        assertThat(response.getDurationMs()).isEqualTo(300000L);
    }

    @Test
    @DisplayName("getRestoreStatus: throws when log not found")
    void getRestoreStatus_NotFound() {
        when(restoreLogRepo.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restoreService.getRestoreStatus(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Restore log not found");
    }

    // ── listRestores ───────────────────────────────────────────

    @Test
    @DisplayName("listRestores: returns paginated restore logs")
    void listRestores_ReturnsPaged() {
        Page<RestoreLog> pagedResult = new PageImpl<>(
                List.of(sampleRestoreLog),
                PageRequest.of(0, 20),
                1
        );
        when(restoreLogRepo.findAllByOrderByStartedAtDesc(any())).thenReturn(pagedResult);

        Page<RestoreResponse> result = restoreService.listRestores(PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent().get(0).getStatus()).isEqualTo(RestoreStatus.COMPLETED);
    }

    @Test
    @DisplayName("listRestores: returns empty page when none exist")
    void listRestores_Empty() {
        when(restoreLogRepo.findAllByOrderByStartedAtDesc(any()))
                .thenReturn(new PageImpl<>(List.of()));

        Page<RestoreResponse> result = restoreService.listRestores(PageRequest.of(0, 20));

        assertThat(result.getContent()).isEmpty();
    }
}
