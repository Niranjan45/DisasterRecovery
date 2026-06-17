package com.drbackup.service.impl;

import com.drbackup.config.BackupProperties;
import com.drbackup.dto.RestoreRequest;
import com.drbackup.dto.RestoreResponse;
import com.drbackup.entity.BackupMetadata;
import com.drbackup.entity.RestoreLog;
import com.drbackup.enums.BackupStatus;
import com.drbackup.enums.RestoreStatus;
import com.drbackup.enums.RestoreType;
import com.drbackup.exception.ResourceNotFoundException;
import com.drbackup.exception.ValidationException;
import com.drbackup.repository.BackupMetadataRepository;
import com.drbackup.repository.RestoreLogRepository;
import com.drbackup.service.NotificationService;
import com.drbackup.service.RestoreService;

import com.drbackup.util.ChecksumUtil;
import com.drbackup.util.CompressionUtil;
import com.drbackup.util.EncryptionUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
@RequiredArgsConstructor
public class RestoreServiceImpl implements RestoreService {

    private final BackupMetadataRepository backupRepo;
    private final RestoreLogRepository restoreLogRepo;
    private final BackupProperties backupProperties;
    private final Localstorageservice s3Service;
    private final ChecksumUtil checksumUtil;
    private final CompressionUtil compressionUtil;
    private final EncryptionUtil encryptionUtil;
    private final NotificationService notificationService;

    private static final DateTimeFormatter TIMESTAMP_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    @Async("restoreTaskExecutor")
    @Override
    public CompletableFuture<RestoreResponse> restoreFromBackup(UUID backupId, RestoreRequest request) {
        BackupMetadata backup = backupRepo.findById(backupId)
                .orElseThrow(() -> new ResourceNotFoundException("Backup not found: " + backupId));

        if (backup.getStatus() != BackupStatus.COMPLETED) {
            throw new ValidationException("Backup " + backupId + " is not COMPLETED (current: " + backup.getStatus() + ")");
        }

        if (request.getRestoreType() == RestoreType.PARTIAL
                && (request.getTables() == null || request.getTables().isEmpty())) {
            throw new ValidationException("tables[] is required for PARTIAL restore");
        }

        RestoreLog restoreLog = restoreLogRepo.save(RestoreLog.builder()
                .backupMetadata(backup)
                .status(RestoreStatus.PENDING)
                .restoreType(request.getRestoreType())
                .startedAt(LocalDateTime.now())
                .restoredBy(request.getRestoredBy() != null ? request.getRestoredBy() : "system")
                .targetPath(request.getTargetDir())
                .build());

        long startMs = System.currentTimeMillis();

        try {
            restoreLog.setStatus(RestoreStatus.IN_PROGRESS);
            restoreLogRepo.save(restoreLog);

         // 1. Copy backup from local storage

            String timestamp = LocalDateTime.now().format(TIMESTAMP_FMT);

            Path localBackupPath = Path.of(backupProperties.getLocalPath());
            Files.createDirectories(localBackupPath);

            Path sourceBackup = Paths.get(backup.getLocation());

            if (!Files.exists(sourceBackup)) {
                throw new ValidationException(
                        "Backup file not found: " + backup.getLocation());
            }

            Path encryptedPath = localBackupPath.resolve(
                    "restore_" + restoreLog.getId() + "_" + timestamp + ".enc");

            Files.copy(
                    sourceBackup,
                    encryptedPath,
                    StandardCopyOption.REPLACE_EXISTING
            );

            // 2. Validate checksum
            boolean checksumValid = false;
            if (backup.getChecksum() != null) {
                checksumValid = checksumUtil.validateChecksum(encryptedPath, backup.getChecksum());
                if (!checksumValid) {
                    throw new ValidationException("Checksum mismatch — backup may be corrupted");
                }
            }

            // 3. Decrypt
            Path decryptedPath = encryptedPath;
            if (backup.isEncrypted()) {
                Path decPath = localBackupPath.resolve("restore_" + restoreLog.getId() + "_dec.gz");
                encryptionUtil.decryptFile(encryptedPath, decPath);
                Files.deleteIfExists(encryptedPath);
                decryptedPath = decPath;
            }

            // 4. Decompress + Restore
            int filesRestored = 0;
            switch (request.getRestoreType()) {
                case FULL, DATABASE_ONLY -> {
                    Path dumpPath = localBackupPath.resolve("restore_" + restoreLog.getId() + ".dump");
                    if (backup.isCompressed()) {
                        compressionUtil.decompressFile(decryptedPath, dumpPath);
                        Files.deleteIfExists(decryptedPath);
                    } else {
                        dumpPath = decryptedPath;
                    }
                    restoreDatabase(dumpPath, null);
                    Files.deleteIfExists(dumpPath);
                }
                case PARTIAL -> {
                    Path dumpPath = localBackupPath.resolve("restore_" + restoreLog.getId() + ".dump");
                    if (backup.isCompressed()) {
                        compressionUtil.decompressFile(decryptedPath, dumpPath);
                        Files.deleteIfExists(decryptedPath);
                    } else {
                        dumpPath = decryptedPath;
                    }
                    restoreDatabase(dumpPath, request.getTables());
                    Files.deleteIfExists(dumpPath);
                }
                case FILES_ONLY -> {
                    Path targetDir = Path.of(
                            request.getTargetDir() != null ? request.getTargetDir()
                                    : backupProperties.getLocalPath() + "/restored_" + restoreLog.getId());
                    compressionUtil.extractArchive(decryptedPath, targetDir);
                    Files.deleteIfExists(decryptedPath);
                    filesRestored = countFiles(targetDir);
                }
            }

            long durationMs = System.currentTimeMillis() - startMs;
            restoreLog.setStatus(RestoreStatus.COMPLETED);
            restoreLog.setCompletedAt(LocalDateTime.now());
            restoreLog.setDurationMs(durationMs);
            restoreLog.setChecksumValidated(checksumValid);
            restoreLog.setFilesRestored(filesRestored);
            restoreLogRepo.save(restoreLog);

            notificationService.notifyRestoreCompleted(restoreLog.getId(), backupId, durationMs);
            log.info("✅ Restore completed: {} in {}ms", restoreLog.getId(), durationMs);

        } catch (Exception e) {
            restoreLog.setStatus(RestoreStatus.FAILED);
            restoreLog.setCompletedAt(LocalDateTime.now());
            restoreLog.setErrorMessage(e.getMessage());
            restoreLogRepo.save(restoreLog);
            notificationService.notifyRestoreFailed(restoreLog.getId(), e.getMessage());
            log.error("❌ Restore failed: {}", e.getMessage(), e);
        }

        return CompletableFuture.completedFuture(toResponse(restoreLog));
    }

    @Override
    @Transactional(readOnly = true)
    public RestoreResponse getRestoreStatus(UUID id) {
        RestoreLog log = restoreLogRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Restore log not found: " + id));
        return toResponse(log);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<RestoreResponse> listRestores(Pageable pageable) {
        return restoreLogRepo.findAllByOrderByStartedAtDesc(pageable).map(this::toResponse);
    }

    // ──────────────────────────────────────────────────────────
    // HELPERS
    // ──────────────────────────────────────────────────────────

    private void restoreDatabase(Path dumpPath, List<String> tables)
            throws IOException, InterruptedException {
        String host = System.getenv().getOrDefault("DB_HOST", "localhost");
        String port = System.getenv().getOrDefault("DB_PORT", "5432");
        String dbName = System.getenv().getOrDefault("DB_NAME", "dr_backup_db");
        String user = System.getenv().getOrDefault("DB_USER", "postgres");
        String password = System.getenv().getOrDefault("DB_PASSWORD", "");

        List<String> cmd;
        if (tables == null || tables.isEmpty()) {
            cmd = List.of("pg_restore", "-h", host, "-p", port, "-U", user, "-d", dbName,
                    "--clean", "--if-exists", "-Fc", dumpPath.toAbsolutePath().toString());
        } else {
            // partial restore — one table at a time
            for (String table : tables) {
                List<String> tableCmd = List.of("pg_restore", "-h", host, "-p", port, "-U", user,
                        "-d", dbName, "-t", table, "--data-only", "-Fc",
                        dumpPath.toAbsolutePath().toString());
                runProcess(tableCmd, password);
                log.info("Restored table: {}", table);
            }
            return;
        }
        runProcess(cmd, password);
    }

    private void runProcess(List<String> cmd, String pgPassword)
            throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("PGPASSWORD", pgPassword);
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        int exit = proc.waitFor();
        if (exit != 0) {
            String err = new String(proc.getInputStream().readAllBytes());
            throw new IOException("pg_restore failed (exit " + exit + "): " + err);
        }
    }

    private int countFiles(Path dir) throws IOException {
        try (var stream = Files.walk(dir)) {
            return (int) stream.filter(Files::isRegularFile).count();
        }
    }

    private RestoreResponse toResponse(RestoreLog r) {
        return RestoreResponse.builder()
                .id(r.getId())
                .backupId(r.getBackupMetadata() != null ? r.getBackupMetadata().getId() : null)
                .status(r.getStatus())
                .restoreType(r.getRestoreType())
                .startedAt(r.getStartedAt())
                .completedAt(r.getCompletedAt())
                .durationMs(r.getDurationMs())
                .restoredBy(r.getRestoredBy())
                .targetPath(r.getTargetPath())
                .checksumValidated(r.isChecksumValidated())
                .filesRestored(r.getFilesRestored())
                .errorMessage(r.getErrorMessage())
                .notes(r.getNotes())
                .createdAt(r.getCreatedAt())
                .build();
    }
}
