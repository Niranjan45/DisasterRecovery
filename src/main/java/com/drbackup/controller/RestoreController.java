package com.drbackup.controller;

import com.drbackup.dto.ApiResponse;
import com.drbackup.dto.RestoreRequest;
import com.drbackup.dto.RestoreResponse;
import com.drbackup.enums.RestoreType;
import com.drbackup.service.RestoreService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/restore")
@RequiredArgsConstructor
@Tag(name = "Restore", description = "Restore management APIs")
public class RestoreController {

    private final RestoreService restoreService;

    // POST /restore/{backupId}
    @PostMapping("/{backupId}")
    @Operation(summary = "Start a restore from a backup",
               description = "Triggers restore asynchronously. restoreType: FULL | PARTIAL | DATABASE_ONLY | FILES_ONLY")
    public ResponseEntity<ApiResponse<String>> startRestore(
            @Parameter(description = "Backup ID to restore from") @PathVariable UUID backupId,
            @RequestBody RestoreRequest request) {

        if (request.getRestoreType() == RestoreType.PARTIAL
                && (request.getTables() == null || request.getTables().isEmpty())) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("tables[] is required for PARTIAL restore"));
        }

        restoreService.restoreFromBackup(backupId, request);

        return ResponseEntity.accepted()
                .body(ApiResponse.accepted(
                        request.getRestoreType() + " restore started",
                        "Use GET /restore/list to track status"));
    }

    // GET /restore/status/{id}
    @GetMapping("/status/{id}")
    @Operation(summary = "Get restore operation status")
    public ResponseEntity<ApiResponse<RestoreResponse>> getStatus(
            @Parameter(description = "Restore log ID") @PathVariable UUID id) {
        RestoreResponse response = restoreService.getRestoreStatus(id);
        return ResponseEntity.ok(ApiResponse.ok("Restore log found", response));
    }

    // GET /restore/list
    @GetMapping("/list")
    @Operation(summary = "List all restore operations (paginated)")
    public ResponseEntity<ApiResponse<Page<RestoreResponse>>> listRestores(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<RestoreResponse> restores = restoreService.listRestores(
                PageRequest.of(page, size, Sort.by("startedAt").descending()));
        return ResponseEntity.ok(ApiResponse.ok("Restore logs retrieved", restores));
    }
}
