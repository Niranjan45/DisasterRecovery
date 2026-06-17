package com.drbackup.dto;

import com.drbackup.enums.BackupCategory;
import com.drbackup.enums.BackupStatus;
import com.drbackup.enums.BackupType;
import com.drbackup.enums.RestoreStatus;
import com.drbackup.enums.RestoreType;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

// ── Backup Request ──────────────────────────────────────────
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
class BackupRequestDto {
    @NotNull(message = "Backup type is required")
    private BackupType type;

    @Builder.Default
    private BackupCategory category = BackupCategory.DATABASE;

    private String sourceDir; // required when category = FILES
}

// ── Backup Response ─────────────────────────────────────────
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
class BackupResponseDto {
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
}

// ── Restore Request ─────────────────────────────────────────
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
class RestoreRequestDto {
    @Builder.Default
    private RestoreType restoreType = RestoreType.FULL;

    private String targetDir;
    private List<String> tables; // for partial DB restore
    private String restoredBy;
}

// ── Restore Response ────────────────────────────────────────
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
class RestoreResponseDto {
    private UUID id;
    private UUID backupId;
    private RestoreStatus status;
    private RestoreType restoreType;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private Long durationMs;
    private String restoredBy;
    private String targetPath;
    private boolean checksumValidated;
    private Integer filesRestored;
    private String errorMessage;
    private String notes;
}

// ── Generic API Response ────────────────────────────────────
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
class ApiResponseDto<T> {
    private boolean success;
    private String message;
    private T data;
    private LocalDateTime timestamp;

    public static <T> ApiResponseDto<T> ok(String message, T data) {
        return ApiResponseDto.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .timestamp(LocalDateTime.now())
                .build();
    }

    public static <T> ApiResponseDto<T> error(String message) {
        return ApiResponseDto.<T>builder()
                .success(false)
                .message(message)
                .timestamp(LocalDateTime.now())
                .build();
    }
}

// ── Paginated Response ──────────────────────────────────────
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
class PagedResponseDto<T> {
    private List<T> content;
    private long totalElements;
    private int totalPages;
    private int page;
    private int size;
}
