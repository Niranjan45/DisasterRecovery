package com.drbackup.controller;

import com.drbackup.config.BackupProperties;
import com.drbackup.dto.ApiResponse;
import com.drbackup.enums.BackupStatus;
import com.drbackup.enums.RestoreStatus;
import com.drbackup.repository.BackupMetadataRepository;
import com.drbackup.repository.RestoreLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/health")
@RequiredArgsConstructor
@Tag(name = "Health", description = "System health and DR metrics")
public class HealthController {

    private final BackupMetadataRepository backupRepo;
    private final RestoreLogRepository restoreLogRepo;
    private final BackupProperties backupProperties;

    @GetMapping
    @Operation(summary = "Get system health and DR metrics")
    public ResponseEntity<ApiResponse<Map<String, Object>>> health() {
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("status", "UP");
        metrics.put("timestamp", LocalDateTime.now());
        metrics.put("rpoTargetMinutes", backupProperties.getRpoTargetMinutes());
        metrics.put("rtoTargetMinutes", backupProperties.getRtoTargetMinutes());

        // Backup stats
        Map<String, Object> backupStats = new LinkedHashMap<>();
        backupStats.put("total", backupRepo.count());
        backupStats.put("completed", backupRepo.countByStatus(BackupStatus.COMPLETED));
        backupStats.put("failed", backupRepo.countByStatus(BackupStatus.FAILED));
        backupStats.put("inProgress", backupRepo.countByStatus(BackupStatus.IN_PROGRESS));
        Long totalSizeBytes = backupRepo.sumSizeBytesCompleted();
        backupStats.put("totalStorageBytes", totalSizeBytes != null ? totalSizeBytes : 0);
        metrics.put("backups", backupStats);

        // Restore stats
        Map<String, Object> restoreStats = new LinkedHashMap<>();
        restoreStats.put("total", restoreLogRepo.count());
        restoreStats.put("completed", restoreLogRepo.countByStatus(RestoreStatus.COMPLETED));
        restoreStats.put("failed", restoreLogRepo.countByStatus(RestoreStatus.FAILED));
        metrics.put("restores", restoreStats);

        return ResponseEntity.ok(ApiResponse.ok("System healthy", metrics));
    }
}
