package com.drbackup.dto;

import com.drbackup.enums.BackupCategory;
import com.drbackup.enums.BackupStatus;
import com.drbackup.enums.BackupType;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BackupResponse {
    private UUID id;
    private BackupType type;
    private BackupCategory category;
    private BackupStatus status;
    private String location;
    private Long sizeBytes;
    private String checksum;
    private boolean compressed;
    private boolean encrypted;
    private String region;
    private Long durationMs;
    private LocalDateTime timestamp;
    private LocalDateTime retentionExpiresAt;
    private String errorMessage;
    private UUID parentBackupId;
    private LocalDateTime createdAt;
}
