package com.drbackup.entity;

import com.drbackup.enums.BackupCategory;
import com.drbackup.enums.BackupStatus;
import com.drbackup.enums.BackupType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Entity
@Table(
    name = "backup_metadata",
    indexes = {
        @Index(name = "idx_backup_status", columnList = "status"),
        @Index(name = "idx_backup_type", columnList = "type"),
        @Index(name = "idx_backup_timestamp", columnList = "timestamp"),
        @Index(name = "idx_backup_category", columnList = "category")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BackupMetadata {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BackupType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private BackupCategory category = BackupCategory.DATABASE;

    @Column(nullable = false)
    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();

    @Column(nullable = false, length = 1024)
    private String location; // S3 URI or local path

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private BackupStatus status = BackupStatus.PENDING;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    @Column(length = 64)
    private String checksum; // SHA-256

    @Column(name = "encryption_iv", length = 32)
    private String encryptionIv;

    @Builder.Default
    private boolean compressed = false;

    @Builder.Default
    private boolean encrypted = false;

    @Column(name = "parent_backup_id")
    private UUID parentBackupId;

    @Column(length = 50)
    @Builder.Default
    private String region = "us-east-1";

    @Column(name = "retention_expires_at")
    private LocalDateTime retentionExpiresAt;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "duration_ms")
    private Long durationMs;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "backupMetadata", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<RestoreLog> restoreLogs;
}
