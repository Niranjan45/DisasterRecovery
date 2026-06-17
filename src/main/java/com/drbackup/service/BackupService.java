package com.drbackup.service;

import com.drbackup.dto.BackupRequest;
import com.drbackup.dto.BackupResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface BackupService {

    CompletableFuture<BackupResponse> runFullBackup();

    CompletableFuture<BackupResponse> runIncrementalBackup();

    CompletableFuture<BackupResponse> runDifferentialBackup();

    CompletableFuture<BackupResponse> backupFiles(String sourceDir);

    BackupResponse getBackupStatus(UUID id);

    Page<BackupResponse> listBackups(Pageable pageable);

    void deleteBackup(UUID id);

    int enforceRetentionPolicy();
}
