package com.drbackup.util;

import com.drbackup.config.BackupProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.*;
import javax.crypto.spec.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;

@Slf4j
@Component
@RequiredArgsConstructor
public class EncryptionUtil {

    private static final String ALGORITHM = "AES/CBC/PKCS5Padding";
    private static final String KEY_ALGORITHM = "AES";
    private static final int IV_LENGTH = 16;
    private static final int KEY_LENGTH = 32; // 256-bit

    private final BackupProperties backupProperties;

    private SecretKeySpec getKey() {
        byte[] keyBytes = backupProperties.getEncryptionKey().getBytes();
        byte[] key = new byte[KEY_LENGTH];
        System.arraycopy(keyBytes, 0, key, 0, Math.min(keyBytes.length, KEY_LENGTH));
        return new SecretKeySpec(key, KEY_ALGORITHM);
    }

    /**
     * Encrypt inputPath → outputPath.
     * The IV (16 bytes) is prepended to the encrypted file.
     * @return hex-encoded IV
     */
    public String encryptFile(Path inputPath, Path outputPath) throws Exception {
        byte[] iv = new byte[IV_LENGTH];
        new SecureRandom().nextBytes(iv);
        IvParameterSpec ivSpec = new IvParameterSpec(iv);

        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, getKey(), ivSpec);

        try (InputStream in = new BufferedInputStream(Files.newInputStream(inputPath));
             OutputStream out = new BufferedOutputStream(Files.newOutputStream(outputPath))) {

            out.write(iv); // prepend IV

            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                byte[] enc = cipher.update(buffer, 0, read);
                if (enc != null) out.write(enc);
            }
            byte[] finalBytes = cipher.doFinal();
            if (finalBytes != null) out.write(finalBytes);
        }

        String ivHex = bytesToHex(iv);
        log.info("Encrypted {} → {}", inputPath.getFileName(), outputPath.getFileName());
        return ivHex;
    }

    /**
     * Decrypt inputPath → outputPath.
     * Reads IV from the first 16 bytes of the encrypted file.
     */
    public void decryptFile(Path inputPath, Path outputPath) throws Exception {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(inputPath));
             OutputStream out = new BufferedOutputStream(Files.newOutputStream(outputPath))) {

            byte[] iv = in.readNBytes(IV_LENGTH);
            IvParameterSpec ivSpec = new IvParameterSpec(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, getKey(), ivSpec);

            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                byte[] dec = cipher.update(buffer, 0, read);
                if (dec != null) out.write(dec);
            }
            byte[] finalBytes = cipher.doFinal();
            if (finalBytes != null) out.write(finalBytes);
        }

        log.info("Decrypted {} → {}", inputPath.getFileName(), outputPath.getFileName());
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
