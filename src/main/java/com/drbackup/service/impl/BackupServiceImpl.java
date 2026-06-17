package com.drbackup.service.impl;

import com.drbackup.config.BackupProperties;
import com.drbackup.dto.BackupResponse;
import com.drbackup.entity.BackupMetadata;
import com.drbackup.enums.*;
import com.drbackup.exception.ResourceNotFoundException;
import com.drbackup.repository.BackupMetadataRepository;
import com.drbackup.service.BackupService;

import com.drbackup.service.NotificationService;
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
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
@RequiredArgsConstructor
public class BackupServiceImpl implements BackupService {

    private final BackupMetadataRepository backupRepo;
    private final BackupProperties backupProperties;
    private final Localstorageservice storageService;   // ← replaces S3StorageService
    private final ChecksumUtil checksumUtil;
    private final CompressionUtil compressionUtil;
    private final EncryptionUtil encryptionUtil;
    private final NotificationService notificationService;

    private static final DateTimeFormatter TIMESTAMP_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    // ── Public API ─────────────────────────────────────────────

    @Async("backupTaskExecutor")
    @Override
    public CompletableFuture<BackupResponse> runFullBackup() {
        return CompletableFuture.completedFuture(
                executeDbBackup(BackupType.FULL, null));
    }

    @Async("backupTaskExecutor")
    @Override
    public CompletableFuture<BackupResponse> runIncrementalBackup() {
        Optional<BackupMetadata> parent = backupRepo
                .findTopByStatusAndCategoryOrderByTimestampDesc(
                        BackupStatus.COMPLETED, BackupCategory.DATABASE);
        return CompletableFuture.completedFuture(
                executeDbBackup(BackupType.INCREMENTAL,
                        parent.map(BackupMetadata::getId).orElse(null)));
    }

    @Async("backupTaskExecutor")
    @Override
    public CompletableFuture<BackupResponse> runDifferentialBackup() {
        Optional<BackupMetadata> lastFull = backupRepo
                .findTopByStatusAndTypeAndCategoryOrderByTimestampDesc(
                        BackupStatus.COMPLETED, BackupType.FULL, BackupCategory.DATABASE);
        return CompletableFuture.completedFuture(
                executeDbBackup(BackupType.DIFFERENTIAL,
                        lastFull.map(BackupMetadata::getId).orElse(null)));
    }

    @Async("backupTaskExecutor")
    @Override
    public CompletableFuture<BackupResponse> backupFiles(String sourceDir) {
        return CompletableFuture.completedFuture(
                executeFileBackup(Path.of(sourceDir)));
    }

    @Override
    @Transactional(readOnly = true)
    public BackupResponse getBackupStatus(UUID id) {
        BackupMetadata backup = backupRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Backup not found: " + id));
        return toResponse(backup);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<BackupResponse> listBackups(Pageable pageable) {
        return backupRepo.findAllByOrderByTimestampDesc(pageable).map(this::toResponse);
    }

    @Override
    @Transactional
    public void deleteBackup(UUID id) {
        BackupMetadata backup = backupRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Backup not found: " + id));
        backup.setRetentionExpiresAt(LocalDateTime.now());
        backupRepo.save(backup);
        enforceRetentionPolicy();
    }

    @Override
    @Transactional
    public int enforceRetentionPolicy() {
        List<BackupMetadata> expired = backupRepo
                .findByStatusAndRetentionExpiresAtBefore(
                        BackupStatus.COMPLETED, LocalDateTime.now());
        int count = 0;
        for (BackupMetadata backup : expired) {
            try {
                if (backup.getLocation() != null
                        && !backup.getLocation().equals("pending")) {
                    storageService.delete(backup.getLocation());
                }
                backupRepo.delete(backup);
                count++;
                log.info("Deleted expired backup: {}", backup.getId());
            } catch (Exception e) {
                log.error("Failed to delete backup {}: {}", backup.getId(), e.getMessage());
            }
        }
        return count;
    }

    // ── Core DB Backup Pipeline ────────────────────────────────

    private BackupResponse executeDbBackup(BackupType type, UUID parentId) {
        String timestamp = LocalDateTime.now().format(TIMESTAMP_FMT);
        Path tempDir = Path.of(System.getProperty("java.io.tmpdir"), "dr-temp");
        Path rawDump = tempDir.resolve(type.name().toLowerCase() + "_db_" + timestamp + ".dump");

        // Create record in DB
        BackupMetadata record = backupRepo.save(BackupMetadata.builder()
                .type(type)
                .category(BackupCategory.DATABASE)
                .status(BackupStatus.PENDING)
                .location("pending")
                .parentBackupId(parentId)
                .retentionExpiresAt(
                        LocalDateTime.now().plusDays(backupProperties.getRetentionDays()))
                .build());

        notificationService.notifyBackupStarted(record.getId(), type.name());
        long startMs = System.currentTimeMillis();

        try {
            Files.createDirectories(tempDir);
            record.setStatus(BackupStatus.IN_PROGRESS);
            backupRepo.save(record);

            // 1. Dump the database
            dumpDatabase(rawDump);

            // 2. Compress + Encrypt in temp directory
            ProcessedFile processed = processBackupFile(rawDump, type.name().toLowerCase(), timestamp);

            // 3. Move to local storage (primary + secondary)
            String filename = processed.finalPath().getFileName().toString();
            String storageKey = type.name().toLowerCase() + "/" + timestamp + "/" + filename;
            String storedLocation = storageService.storeBoth(processed.finalPath(), storageKey);

            // 4. Cleanup temp file
            Files.deleteIfExists(processed.finalPath());

            // 5. Update record
            long durationMs = System.currentTimeMillis() - startMs;
            record.setStatus(BackupStatus.COMPLETED);
            record.setLocation(storedLocation);
            record.setChecksum(processed.checksum());
            record.setSizeBytes(processed.sizeBytes());
            record.setEncryptionIv(processed.iv());
            record.setCompressed(backupProperties.isCompressionEnabled());
            record.setEncrypted(backupProperties.isEncryptionEnabled());
            record.setDurationMs(durationMs);
            backupRepo.save(record);

            notificationService.notifyBackupCompleted(
                    record.getId(), type.name(), durationMs, processed.sizeBytes());
            log.info("✅ {} backup completed: {} in {}ms → {}",
                    type, record.getId(), durationMs, storedLocation);

        } catch (Exception e) {
            record.setStatus(BackupStatus.FAILED);
            record.setErrorMessage(e.getMessage());
            backupRepo.save(record);
            notificationService.notifyBackupFailed(record.getId(), type.name(), e.getMessage());
            log.error("❌ {} backup failed: {}", type, e.getMessage(), e);
            cleanupFile(rawDump);
        }

        return toResponse(record);
    }

    // ── Core File Backup Pipeline ──────────────────────────────

    private BackupResponse executeFileBackup(Path sourceDir) {
        String timestamp = LocalDateTime.now().format(TIMESTAMP_FMT);
        Path tempDir = Path.of(System.getProperty("java.io.tmpdir"), "dr-temp");
        Path archivePath  = tempDir.resolve("files_" + timestamp + ".tar.gz");
        Path encryptedPath = tempDir.resolve("files_" + timestamp + ".tar.gz.enc");

        BackupMetadata record = backupRepo.save(BackupMetadata.builder()
                .type(BackupType.FULL)
                .category(BackupCategory.FILES)
                .status(BackupStatus.PENDING)
                .location("pending")
                .retentionExpiresAt(
                        LocalDateTime.now().plusDays(backupProperties.getRetentionDays()))
                .build());

        long startMs = System.currentTimeMillis();

        try {
            Files.createDirectories(tempDir);
            record.setStatus(BackupStatus.IN_PROGRESS);
            backupRepo.save(record);

            // 1. Archive directory
            compressionUtil.archiveDirectory(sourceDir, archivePath);

            // 2. Encrypt
            String iv = null;
            Path finalPath = archivePath;
            if (backupProperties.isEncryptionEnabled()) {
                iv = encryptionUtil.encryptFile(archivePath, encryptedPath);
                Files.deleteIfExists(archivePath);
                finalPath = encryptedPath;
            }

            // 3. Checksum + size
            String checksum = checksumUtil.computeFileChecksum(finalPath);
            long sizeBytes = Files.size(finalPath);

            // 4. Store locally
            String filename = finalPath.getFileName().toString();
            String storageKey = "files/" + timestamp + "/" + filename;
            String storedLocation = storageService.storeBoth(finalPath, storageKey);

            Files.deleteIfExists(finalPath);

            long durationMs = System.currentTimeMillis() - startMs;
            record.setStatus(BackupStatus.COMPLETED);
            record.setLocation(storedLocation);
            record.setChecksum(checksum);
            record.setSizeBytes(sizeBytes);
            record.setEncryptionIv(iv);
            record.setCompressed(true);
            record.setEncrypted(backupProperties.isEncryptionEnabled());
            record.setDurationMs(durationMs);
            backupRepo.save(record);

            log.info("✅ File backup completed: {} → {}", record.getId(), storedLocation);

        } catch (Exception e) {
            record.setStatus(BackupStatus.FAILED);
            record.setErrorMessage(e.getMessage());
            backupRepo.save(record);
            log.error("❌ File backup failed: {}", e.getMessage(), e);
            cleanupFile(archivePath);
            cleanupFile(encryptedPath);
        }

        return toResponse(record);
    }

    // ── Helpers ────────────────────────────────────────────────

    private void dumpDatabase(Path outputPath) throws IOException, InterruptedException {
        String host     = System.getenv().getOrDefault("DB_HOST", "localhost");
        String port     = System.getenv().getOrDefault("DB_PORT", "5432");
        String dbName   = System.getenv().getOrDefault("DB_NAME", "dr_backup_db");
        String user     = System.getenv().getOrDefault("DB_USER", "postgres");
        String password = System.getenv().getOrDefault("DB_PASSWORD", "");

        ProcessBuilder pb = new ProcessBuilder(
                "pg_dump",
                "-h", host,
                "-p", port,
                "-U", user,
                "-d", dbName,
                "-Fc", "-Z", "0",
                "-f", outputPath.toAbsolutePath().toString()
        );
        pb.environment().put("PGPASSWORD", password);
        pb.redirectErrorStream(true);

        Process proc = pb.start();
        int exit = proc.waitFor();
        if (exit != 0) {
            String err = new String(proc.getInputStream().readAllBytes());
            throw new IOException("pg_dump failed (exit " + exit + "): " + err);
        }
        log.info("DB dump created: {} ({}KB)",
                outputPath.getFileName(), Files.size(outputPath) / 1024);
    }

    private ProcessedFile processBackupFile(Path rawPath, String prefix, String timestamp)
            throws Exception {
        Path tempDir = rawPath.getParent();
        Path compressedPath = tempDir.resolve(prefix + "_" + timestamp + ".dump.gz");
        Path encryptedPath  = tempDir.resolve(prefix + "_" + timestamp + ".dump.gz.enc");

        Path workingPath = rawPath;

        if (backupProperties.isCompressionEnabled()) {
            compressionUtil.compressFile(rawPath, compressedPath);
            Files.deleteIfExists(rawPath);
            workingPath = compressedPath;
        }

        String iv = null;
        if (backupProperties.isEncryptionEnabled()) {
            iv = encryptionUtil.encryptFile(workingPath, encryptedPath);
            Files.deleteIfExists(workingPath);
            workingPath = encryptedPath;
        }

        String checksum = checksumUtil.computeFileChecksum(workingPath);
        long sizeBytes  = Files.size(workingPath);

        return new ProcessedFile(workingPath, checksum, sizeBytes, iv);
    }

    private void cleanupFile(Path path) {
        try { if (path != null) Files.deleteIfExists(path); }
        catch (IOException ignored) {}
    }

    private BackupResponse toResponse(BackupMetadata b) {
        return BackupResponse.builder()
                .id(b.getId())
                .type(b.getType())
                .category(b.getCategory())
                .status(b.getStatus())
                .location(b.getLocation())
                .sizeBytes(b.getSizeBytes())
                .checksum(b.getChecksum())
                .compressed(b.isCompressed())
                .encrypted(b.isEncrypted())
                .region("local")
                .durationMs(b.getDurationMs())
                .timestamp(b.getTimestamp())
                .retentionExpiresAt(b.getRetentionExpiresAt())
                .errorMessage(b.getErrorMessage())
                .parentBackupId(b.getParentBackupId())
                .createdAt(b.getCreatedAt())
                .build();
    }

    private record ProcessedFile(Path finalPath, String checksum, long sizeBytes, String iv) {}
}