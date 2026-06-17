package com.drbackup.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

@Slf4j
@Component
public class CompressionUtil {

    private static final int BUFFER_SIZE = 8192;

    /**
     * Compress a file using GZIP
     */
    public CompressionResult compressFile(Path inputPath, Path outputPath) throws IOException {
        long inputSize = Files.size(inputPath);

        try (InputStream in = new BufferedInputStream(Files.newInputStream(inputPath));
             GZIPOutputStream out = new GZIPOutputStream(new BufferedOutputStream(Files.newOutputStream(outputPath)))) {

            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }

        long outputSize = Files.size(outputPath);
        double ratio = (1.0 - (double) outputSize / inputSize) * 100;
        log.info("Compressed {}: {} → {} bytes ({:.1f}% reduction)",
                inputPath.getFileName(), inputSize, outputSize, ratio);

        return new CompressionResult(inputSize, outputSize, ratio);
    }

    /**
     * Decompress a GZIP file
     */
    public void decompressFile(Path inputPath, Path outputPath) throws IOException {
        try (GZIPInputStream in = new GZIPInputStream(new BufferedInputStream(Files.newInputStream(inputPath)));
             OutputStream out = new BufferedOutputStream(Files.newOutputStream(outputPath))) {

            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
        log.info("Decompressed {} → {}", inputPath.getFileName(), outputPath.getFileName());
    }

    /**
     * Archive a directory into a tar.gz file using ProcessBuilder
     */
    public void archiveDirectory(Path sourceDir, Path outputTarGz) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(
                "tar", "-czf", outputTarGz.toAbsolutePath().toString(),
                "-C", sourceDir.getParent().toAbsolutePath().toString(),
                sourceDir.getFileName().toString()
        );
        pb.redirectErrorStream(true);
        Process process = pb.start();
        int exit = process.waitFor();
        if (exit != 0) {
            String output = new String(process.getInputStream().readAllBytes());
            throw new IOException("tar failed with exit code " + exit + ": " + output);
        }
        log.info("Archived {} → {}", sourceDir, outputTarGz.getFileName());
    }

    /**
     * Extract a tar.gz to a target directory
     */
    public void extractArchive(Path archivePath, Path targetDir) throws IOException, InterruptedException {
        Files.createDirectories(targetDir);
        ProcessBuilder pb = new ProcessBuilder(
                "tar", "-xzf", archivePath.toAbsolutePath().toString(),
                "-C", targetDir.toAbsolutePath().toString()
        );
        pb.redirectErrorStream(true);
        Process process = pb.start();
        int exit = process.waitFor();
        if (exit != 0) {
            String output = new String(process.getInputStream().readAllBytes());
            throw new IOException("tar extraction failed: " + output);
        }
        log.info("Extracted {} → {}", archivePath.getFileName(), targetDir);
    }

    public record CompressionResult(long inputSize, long outputSize, double ratio) {}
}
