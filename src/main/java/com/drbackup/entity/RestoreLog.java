package com.drbackup.entity;

import com.drbackup.enums.RestoreStatus;
import com.drbackup.enums.RestoreType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
    name = "restore_logs",
    indexes = {
        @Index(name = "idx_restore_backup_id", columnList = "backup_id"),
        @Index(name = "idx_restore_status", columnList = "status"),
        @Index(name = "idx_restore_started_at", columnList = "started_at")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RestoreLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "backup_id", nullable = false)
    private BackupMetadata backupMetadata;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private RestoreStatus status = RestoreStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "restore_type", nullable = false)
    @Builder.Default
    private RestoreType restoreType = RestoreType.FULL;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "restored_by", length = 100)
    @Builder.Default
    private String restoredBy = "system";

    @Column(name = "target_path", length = 1024)
    private String targetPath;

    @Column(name = "checksum_validated")
    @Builder.Default
    private boolean checksumValidated = false;

    @Column(name = "files_restored")
    private Integer filesRestored;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
