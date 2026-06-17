package com.drbackup;

import com.drbackup.config.BackupProperties;
import com.drbackup.util.EncryptionUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.*;

@DisplayName("EncryptionUtil Unit Tests")
class EncryptionUtilTest {

    @TempDir
    Path tempDir;

    private EncryptionUtil encryptionUtil;

    @BeforeEach
    void setUp() {
        BackupProperties props = new BackupProperties();
        props.setEncryptionKey("test-32-char-encryption-key!!!!"); // exactly 32 chars
        encryptionUtil = new EncryptionUtil(props);
    }

    @Test
    @DisplayName("encryptFile: produces an encrypted file different from original")
    void encryptFile_ProducesDifferentContent() throws Exception {
        Path input = tempDir.resolve("plain.txt");
        Path encrypted = tempDir.resolve("plain.enc");
        Files.writeString(input, "sensitive backup data 1234567890");

        String iv = encryptionUtil.encryptFile(input, encrypted);

        assertThat(encrypted).exists();
        assertThat(iv).isNotBlank();
        assertThat(Files.readAllBytes(encrypted))
                .isNotEqualTo(Files.readAllBytes(input));
    }

    @Test
    @DisplayName("encryptFile then decryptFile: round-trip restores original content")
    void encryptDecrypt_RoundTrip() throws Exception {
        String originalContent = "This is critical backup data! 🔐";
        Path input = tempDir.resolve("original.txt");
        Path encrypted = tempDir.resolve("encrypted.enc");
        Path decrypted = tempDir.resolve("decrypted.txt");

        Files.writeString(input, originalContent);
        encryptionUtil.encryptFile(input, encrypted);
        encryptionUtil.decryptFile(encrypted, decrypted);

        assertThat(Files.readString(decrypted)).isEqualTo(originalContent);
    }

    @Test
    @DisplayName("encryptFile: each call produces different IV (unique ciphertext)")
    void encryptFile_UniqueIvEachTime() throws Exception {
        Path input = tempDir.resolve("source.txt");
        Files.writeString(input, "same content");

        Path enc1 = tempDir.resolve("enc1.enc");
        Path enc2 = tempDir.resolve("enc2.enc");

        String iv1 = encryptionUtil.encryptFile(input, enc1);
        String iv2 = encryptionUtil.encryptFile(input, enc2);

        assertThat(iv1).isNotEqualTo(iv2);
        // Ciphertext should also differ due to different IV
        assertThat(Files.readAllBytes(enc1)).isNotEqualTo(Files.readAllBytes(enc2));
    }

    @Test
    @DisplayName("encryptFile: handles empty file correctly")
    void encryptFile_EmptyFile() throws Exception {
        Path empty = tempDir.resolve("empty.txt");
        Path encrypted = tempDir.resolve("empty.enc");
        Path decrypted = tempDir.resolve("empty_dec.txt");
        Files.writeString(empty, "");

        encryptionUtil.encryptFile(empty, encrypted);
        encryptionUtil.decryptFile(encrypted, decrypted);

        assertThat(Files.readString(decrypted)).isEmpty();
    }

    @Test
    @DisplayName("encryptFile: handles large file (1 MB)")
    void encryptFile_LargeFile() throws Exception {
        byte[] data = new byte[1024 * 1024]; // 1 MB
        for (int i = 0; i < data.length; i++) data[i] = (byte) (i % 256);

        Path input = tempDir.resolve("large.bin");
        Path encrypted = tempDir.resolve("large.enc");
        Path decrypted = tempDir.resolve("large_dec.bin");

        Files.write(input, data);
        encryptionUtil.encryptFile(input, encrypted);
        encryptionUtil.decryptFile(encrypted, decrypted);

        assertThat(Files.readAllBytes(decrypted)).isEqualTo(data);
    }
}
