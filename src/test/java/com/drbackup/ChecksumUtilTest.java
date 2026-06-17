package com.drbackup;

import com.drbackup.util.ChecksumUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

@DisplayName("ChecksumUtil Unit Tests")
class ChecksumUtilTest {

    private final ChecksumUtil checksumUtil = new ChecksumUtil();

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("computeFileChecksum: produces consistent SHA-256 for same content")
    void computeFileChecksum_Consistent() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "hello world");

        String c1 = checksumUtil.computeFileChecksum(file);
        String c2 = checksumUtil.computeFileChecksum(file);

        assertThat(c1).isEqualTo(c2);
        assertThat(c1).hasSize(64); // SHA-256 hex = 64 chars
    }

    @Test
    @DisplayName("computeFileChecksum: different files produce different checksums")
    void computeFileChecksum_DifferentFiles() throws IOException {
        Path f1 = tempDir.resolve("a.txt");
        Path f2 = tempDir.resolve("b.txt");
        Files.writeString(f1, "content A");
        Files.writeString(f2, "content B");

        assertThat(checksumUtil.computeFileChecksum(f1))
                .isNotEqualTo(checksumUtil.computeFileChecksum(f2));
    }

    @Test
    @DisplayName("computeChecksum: produces SHA-256 for byte array")
    void computeChecksum_ByteArray() {
        byte[] data = "backup data".getBytes();
        String checksum = checksumUtil.computeChecksum(data);
        assertThat(checksum).isNotBlank().hasSize(64);
    }

    @Test
    @DisplayName("validateChecksum: returns true for matching checksum")
    void validateChecksum_Matching() throws IOException {
        Path file = tempDir.resolve("valid.txt");
        Files.writeString(file, "secure content");
        String checksum = checksumUtil.computeFileChecksum(file);

        assertThat(checksumUtil.validateChecksum(file, checksum)).isTrue();
    }

    @Test
    @DisplayName("validateChecksum: returns false for mismatched checksum")
    void validateChecksum_Mismatch() throws IOException {
        Path file = tempDir.resolve("tampered.txt");
        Files.writeString(file, "original");

        assertThat(checksumUtil.validateChecksum(file, "wrongchecksum123")).isFalse();
    }

    @Test
    @DisplayName("generateDirectoryManifest: creates entry for each file")
    void generateDirectoryManifest_AllFiles() throws IOException {
        Path dir = tempDir.resolve("backup-dir");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("file1.txt"), "file one");
        Files.writeString(dir.resolve("file2.txt"), "file two");

        Map<String, String> manifest = checksumUtil.generateDirectoryManifest(dir);

        assertThat(manifest).hasSize(2);
        assertThat(manifest).containsKeys("file1.txt", "file2.txt");
        manifest.values().forEach(v -> assertThat(v).hasSize(64));
    }

    @Test
    @DisplayName("generateDirectoryManifest: empty directory gives empty manifest")
    void generateDirectoryManifest_Empty() throws IOException {
        Path emptyDir = tempDir.resolve("empty");
        Files.createDirectories(emptyDir);

        Map<String, String> manifest = checksumUtil.generateDirectoryManifest(emptyDir);

        assertThat(manifest).isEmpty();
    }
}
