package com.drbackup;

import com.drbackup.config.BackupProperties;
import com.drbackup.dto.BackupResponse;
import com.drbackup.entity.BackupMetadata;
import com.drbackup.enums.BackupCategory;
import com.drbackup.enums.BackupStatus;
import com.drbackup.enums.BackupType;
import com.drbackup.exception.ResourceNotFoundException;
import com.drbackup.repository.BackupMetadataRepository;
import com.drbackup.service.NotificationService;
import com.drbackup.service.S3StorageService;
import com.drbackup.service.impl.BackupServiceImpl;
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
@DisplayName("BackupService Unit Tests")
class BackupServiceTest {

    @Mock private BackupMetadataRepository backupRepo;
    @Mock private BackupProperties backupProperties;
    @Mock private S3StorageService s3Service;
    @Mock private ChecksumUtil checksumUtil;
    @Mock private CompressionUtil compressionUtil;
    @Mock private EncryptionUtil encryptionUtil;
    @Mock private NotificationService notificationService;

    @InjectMocks
    private BackupServiceImpl backupService;

    private BackupMetadata sampleBackup;
    private UUID backupId;

    @BeforeEach
    void setUp() {
        backupId = UUID.randomUUID();
        sampleBackup = BackupMetadata.builder()
                .id(backupId)
                .type(BackupType.FULL)
                .category(BackupCategory.DATABASE)
                .status(BackupStatus.COMPLETED)
                .location("s3://dr-backup-primary/backups/full/20240101_120000/full_db.enc")
                .checksum("abc123def456")
                .sizeBytes(1024 * 1024L)
                .compressed(true)
                .encrypted(true)
                .timestamp(LocalDateTime.now())
                .retentionExpiresAt(LocalDateTime.now().plusDays(30))
                .durationMs(5000L)
                .build();
    }

    // ── getBackupStatus ────────────────────────────────────────

    @Test
    @DisplayName("getBackupStatus: returns response when backup exists")
    void getBackupStatus_Found() {
        when(backupRepo.findById(backupId)).thenReturn(Optional.of(sampleBackup));

        BackupResponse response = backupService.getBackupStatus(backupId);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(backupId);
        assertThat(response.getType()).isEqualTo(BackupType.FULL);
        assertThat(response.getStatus()).isEqualTo(BackupStatus.COMPLETED);
        assertThat(response.isCompressed()).isTrue();
        assertThat(response.isEncrypted()).isTrue();
    }

    @Test
    @DisplayName("getBackupStatus: throws ResourceNotFoundException when backup not found")
    void getBackupStatus_NotFound() {
        when(backupRepo.findById(any(UUID.class))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> backupService.getBackupStatus(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Backup not found");
    }

    // ── listBackups ────────────────────────────────────────────

    @Test
    @DisplayName("listBackups: returns paginated results")
    void listBackups_ReturnsPaged() {
        Page<BackupMetadata> pagedResult = new PageImpl<>(
                List.of(sampleBackup),
                PageRequest.of(0, 20),
                1
        );
        when(backupRepo.findAllByOrderByTimestampDesc(any())).thenReturn(pagedResult);

        Page<BackupResponse> result = backupService.listBackups(PageRequest.of(0, 20));

        assertThat(result).isNotNull();
        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getId()).isEqualTo(backupId);
    }

    @Test
    @DisplayName("listBackups: returns empty page when no backups exist")
    void listBackups_EmptyPage() {
        when(backupRepo.findAllByOrderByTimestampDesc(any()))
                .thenReturn(new PageImpl<>(List.of()));

        Page<BackupResponse> result = backupService.listBackups(PageRequest.of(0, 20));

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
    }

    // ── enforceRetentionPolicy ─────────────────────────────────

    @Test
    @DisplayName("enforceRetentionPolicy: deletes expired backups")
    void enforceRetentionPolicy_DeletesExpired() {
        BackupMetadata expired = BackupMetadata.builder()
                .id(UUID.randomUUID())
                .status(BackupStatus.COMPLETED)
                .location("s3://dr-backup-primary/backups/old.enc")
                .retentionExpiresAt(LocalDateTime.now().minusDays(1))
                .build();

        when(backupRepo.findByStatusAndRetentionExpiresAtBefore(
                eq(BackupStatus.COMPLETED), any(LocalDateTime.class)))
                .thenReturn(List.of(expired));
        doNothing().when(s3Service).deleteFromPrimary(anyString());
        when(s3Service.extractS3Key(anyString())).thenReturn("backups/old.enc");

        int deleted = backupService.enforceRetentionPolicy();

        assertThat(deleted).isEqualTo(1);
        verify(backupRepo, times(1)).delete(expired);
    }

    @Test
    @DisplayName("enforceRetentionPolicy: returns 0 when nothing expired")
    void enforceRetentionPolicy_NothingToDelete() {
        when(backupRepo.findByStatusAndRetentionExpiresAtBefore(any(), any()))
                .thenReturn(List.of());

        int deleted = backupService.enforceRetentionPolicy();

        assertThat(deleted).isZero();
        verify(backupRepo, never()).delete(any(BackupMetadata.class));
    }

    // ── deleteBackup ───────────────────────────────────────────

    @Test
    @DisplayName("deleteBackup: marks backup for expiry and cleans up")
    void deleteBackup_Success() {
        when(backupRepo.findById(backupId)).thenReturn(Optional.of(sampleBackup));
        when(backupRepo.save(any())).thenReturn(sampleBackup);
        when(backupRepo.findByStatusAndRetentionExpiresAtBefore(any(), any()))
                .thenReturn(List.of());

        assertThatCode(() -> backupService.deleteBackup(backupId))
                .doesNotThrowAnyException();

        verify(backupRepo).save(argThat(b -> b.getRetentionExpiresAt().isBefore(LocalDateTime.now().plusSeconds(1))));
    }

    @Test
    @DisplayName("deleteBackup: throws when backup not found")
    void deleteBackup_NotFound() {
        when(backupRepo.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> backupService.deleteBackup(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
