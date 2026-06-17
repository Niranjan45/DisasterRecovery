package com.drbackup.controller;

import com.drbackup.dto.ApiResponse;
import com.drbackup.dto.BackupRequest;
import com.drbackup.dto.BackupResponse;
import com.drbackup.enums.BackupCategory;
import com.drbackup.service.BackupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/backup")
@RequiredArgsConstructor
@Tag(name = "Backup", description = "Backup management APIs")
public class BackupController {

    private final BackupService backupService;

    // POST /backup/start
    @PostMapping("/start")
    @Operation(summary = "Start a backup", description = "Triggers a full, incremental, or differential backup asynchronously")
    public ResponseEntity<ApiResponse<String>> startBackup(@Valid @RequestBody BackupRequest request) {
        if (request.getCategory() == BackupCategory.FILES && request.getSourceDir() == null) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("sourceDir is required for FILE backups"));
        }

        switch (request.getType()) {
            case FULL -> backupService.runFullBackup();
            case INCREMENTAL -> backupService.runIncrementalBackup();
            case DIFFERENTIAL -> backupService.runDifferentialBackup();
        }

        return ResponseEntity.accepted()
                .body(ApiResponse.accepted(
                        request.getType() + " backup started asynchronously",
                        "Use GET /backup/list to track status"));
    }

    // GET /backup/status/{id}
    @GetMapping("/status/{id}")
    @Operation(summary = "Get backup status")
    public ResponseEntity<ApiResponse<BackupResponse>> getStatus(
            @Parameter(description = "Backup ID") @PathVariable UUID id) {
        BackupResponse response = backupService.getBackupStatus(id);
        return ResponseEntity.ok(ApiResponse.ok("Backup found", response));
    }

    // GET /backup/list
    @GetMapping("/list")
    @Operation(summary = "List all backups (paginated)")
    public ResponseEntity<ApiResponse<Page<BackupResponse>>> listBackups(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<BackupResponse> backups = backupService.listBackups(
                PageRequest.of(page, size, Sort.by("timestamp").descending()));
        return ResponseEntity.ok(ApiResponse.ok("Backups retrieved", backups));
    }

    // DELETE /backup/{id}
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a backup")
    public ResponseEntity<ApiResponse<Void>> deleteBackup(@PathVariable UUID id) {
        backupService.deleteBackup(id);
        return ResponseEntity.ok(ApiResponse.ok("Backup deleted", null));
    }

    // POST /backup/retention/enforce
    @PostMapping("/retention/enforce")
    @Operation(summary = "Manually enforce retention policy")
    public ResponseEntity<ApiResponse<String>> enforceRetention() {
        int deleted = backupService.enforceRetentionPolicy();
        return ResponseEntity.ok(ApiResponse.ok("Retention enforced", deleted + " expired backups deleted"));
    }
}
