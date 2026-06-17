package com.drbackup.dto;

import com.drbackup.enums.RestoreStatus;
import com.drbackup.enums.RestoreType;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RestoreResponse {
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
    private LocalDateTime createdAt;
}
