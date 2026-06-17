package com.drbackup.service.impl;


import com.drbackup.config.BackupProperties;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class Localstorageservice {

    private final BackupProperties backupProperties;

    private static final DateTimeFormatter TIMESTAMP_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    @Retry(name = "fileStorage")
    public String storePrimary(Path sourcePath, String storageKey) throws IOException {
        Path destination = buildPrimaryPath(storageKey);
        Files.createDirectories(destination.getParent());
        Files.copy(sourcePath, destination, StandardCopyOption.REPLACE_EXISTING);
        log.info("Stored to primary: {}", destination);
        return destination.toAbsolutePath().toString();
    }

 
    @Retry(name = "fileStorage")
    public void storeSecondary(Path sourcePath, String storageKey) throws IOException {
        Path destination = buildSecondaryPath(storageKey);
        Files.createDirectories(destination.getParent());
        Files.copy(sourcePath, destination, StandardCopyOption.REPLACE_EXISTING);
        log.info("Replicated to secondary: {}", destination);
    }

   
    public String storeBoth(Path sourcePath, String storageKey) throws IOException {
        String primaryLocation = storePrimary(sourcePath, storageKey);

     
        try {
            storeSecondary(sourcePath, storageKey);
        } catch (IOException e) {
            log.warn("Secondary replication failed (non-fatal): {}", e.getMessage());
        }

        return primaryLocation;
    }

  

    public void retrieve(String storageLocation, Path destinationPath) throws IOException {
        Path source = Path.of(storageLocation);

        if (!Files.exists(source)) {
         
            log.warn("Primary file not found: {}. Trying secondary...", source);
            source = findInSecondary(storageLocation);
        }

        Files.createDirectories(destinationPath.getParent());
        Files.copy(source, destinationPath, StandardCopyOption.REPLACE_EXISTING);
        log.info("Retrieved: {} → {}", source, destinationPath);
    }


    /**
     * Delete a backup file from primary and secondary storage.
     */
    public void delete(String storageLocation) {
        // Delete primary
        try {
            Path primary = Path.of(storageLocation);
            Files.deleteIfExists(primary);
            // Also try to delete the parent directory if empty
            deleteIfEmpty(primary.getParent());
            log.info("Deleted primary: {}", storageLocation);
        } catch (IOException e) {
            log.error("Failed to delete primary file {}: {}", storageLocation, e.getMessage());
        }

        // Delete secondary replica
        try {
            Path secondary = toSecondaryPath(Path.of(storageLocation));
            Files.deleteIfExists(secondary);
            deleteIfEmpty(secondary.getParent());
            log.info("Deleted secondary replica: {}", secondary);
        } catch (IOException e) {
            log.warn("Failed to delete secondary replica (non-fatal): {}", e.getMessage());
        }
    }

    // ── Storage Key Builder ────────────────────────────────────

    /**
     * Build a storage key from backup type and timestamp.
     * e.g. "full/20240617_100500/full_db_20240617_100500.dump.gz.enc"
     */
    public String buildStorageKey(String backupType, String filename) {
        String timestamp = LocalDateTime.now().format(TIMESTAMP_FMT);
        return backupType.toLowerCase() + "/" + timestamp + "/" + filename;
    }

    // ── Storage Stats ──────────────────────────────────────────

    /**
     * Get total size used by primary storage in bytes.
     */
    public long getTotalStorageBytes() {
        Path primaryDir = Path.of(backupProperties.getLocalPath());
        if (!Files.exists(primaryDir)) return 0L;

        try {
            final long[] total = {0L};
            Files.walkFileTree(primaryDir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    total[0] += attrs.size();
                    return FileVisitResult.CONTINUE;
                }
            });
            return total[0];
        } catch (IOException e) {
            log.error("Failed to calculate storage size: {}", e.getMessage());
            return 0L;
        }
    }

    /**
     * List all backup files in primary storage.
     */
    public List<Path> listBackupFiles() throws IOException {
        Path primaryDir = Path.of(backupProperties.getLocalPath());
        List<Path> files = new ArrayList<>();
        if (!Files.exists(primaryDir)) return files;

        Files.walk(primaryDir)
                .filter(Files::isRegularFile)
                .filter(p -> p.toString().endsWith(".enc") || p.toString().endsWith(".gz"))
                .forEach(files::add);
        return files;
    }

    // ── Private Helpers ────────────────────────────────────────

    private Path buildPrimaryPath(String storageKey) {
        return Path.of(backupProperties.getLocalPath()).resolve(storageKey);
    }

    private Path buildSecondaryPath(String storageKey) {
        return Path.of(backupProperties.getSecondaryPath()).resolve(storageKey);
    }

    private Path toSecondaryPath(Path primaryPath) {
        String primaryBase = backupProperties.getLocalPath();
        String relativePart = primaryBase != null
                ? primaryPath.toAbsolutePath().toString()
                    .replace(Path.of(primaryBase).toAbsolutePath().toString(), "")
                : primaryPath.getFileName().toString();
        return Path.of(backupProperties.getSecondaryPath()).resolve(
                relativePart.startsWith("/") ? relativePart.substring(1) : relativePart);
    }

    private Path findInSecondary(String primaryLocation) throws IOException {
        Path secondaryPath = toSecondaryPath(Path.of(primaryLocation));
        if (Files.exists(secondaryPath)) {
            log.info("Found in secondary storage: {}", secondaryPath);
            return secondaryPath;
        }
        throw new IOException("Backup file not found in primary or secondary storage: " + primaryLocation);
    }

    private void deleteIfEmpty(Path dir) {
        try {
            if (dir != null && Files.isDirectory(dir)) {
                try (var stream = Files.list(dir)) {
                    if (stream.findAny().isEmpty()) {
                        Files.deleteIfExists(dir);
                    }
                }
            }
        } catch (IOException ignored) {}
    }
}