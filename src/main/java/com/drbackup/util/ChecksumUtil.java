package com.drbackup.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
public class ChecksumUtil {

    private static final String SHA_256 = "SHA-256";
    private static final int BUFFER_SIZE = 8192;

    /**
     * Compute SHA-256 checksum of a file
     */
    public String computeFileChecksum(Path filePath) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);
            try (InputStream is = new BufferedInputStream(Files.newInputStream(filePath), BUFFER_SIZE)) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int read;
                while ((read = is.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return bytesToHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    /**
     * Compute SHA-256 checksum of a byte array
     */
    public String computeChecksum(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);
            return bytesToHex(digest.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    /**
     * Validate a file against an expected checksum
     */
    public boolean validateChecksum(Path filePath, String expectedChecksum) throws IOException {
        String actual = computeFileChecksum(filePath);
        boolean valid = actual.equalsIgnoreCase(expectedChecksum);
        if (!valid) {
            log.warn("Checksum mismatch for {}. Expected: {}, Got: {}", filePath, expectedChecksum, actual);
        }
        return valid;
    }

    /**
     * Generate a checksum manifest for all files in a directory
     */
    public Map<String, String> generateDirectoryManifest(Path directory) throws IOException {
        Map<String, String> manifest = new HashMap<>();
        Files.walk(directory)
                .filter(Files::isRegularFile)
                .forEach(file -> {
                    try {
                        String relativePath = directory.relativize(file).toString();
                        manifest.put(relativePath, computeFileChecksum(file));
                    } catch (IOException e) {
                        log.error("Failed to compute checksum for {}: {}", file, e.getMessage());
                    }
                });
        return manifest;
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
