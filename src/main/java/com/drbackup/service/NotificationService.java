package com.drbackup.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final JavaMailSender mailSender;

    @Value("${alert.email:admin@example.com}")
    private String alertEmail;

    @Value("${spring.mail.username:}")
    private String fromEmail;

    public enum AlertLevel { INFO, WARNING, ERROR, SUCCESS }

    @Async("backupTaskExecutor")
    public void sendAlert(String subject, String body, AlertLevel level) {
        if (fromEmail == null || fromEmail.isBlank()) {
            log.warn("Email not configured. Alert skipped: {}", subject);
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail);
            helper.setTo(alertEmail);
            helper.setSubject(emoji(level) + " DR Alert: " + subject);
            helper.setText(buildHtml(subject, body, level), true);
            mailSender.send(message);
            log.info("Alert email sent: {}", subject);
        } catch (MessagingException e) {
            log.error("Failed to send alert email: {}", e.getMessage());
        }
    }

    public void notifyBackupStarted(UUID backupId, String type) {
        sendAlert("Backup Started [" + type.toUpperCase() + "]",
                "Backup ID: " + backupId + "\nType: " + type,
                AlertLevel.INFO);
    }

    public void notifyBackupCompleted(UUID backupId, String type, long durationMs, long sizeBytes) {
        sendAlert("Backup Completed [" + type.toUpperCase() + "]",
                String.format("Backup ID: %s%nType: %s%nDuration: %.2fs%nSize: %.2f MB",
                        backupId, type, durationMs / 1000.0, sizeBytes / 1024.0 / 1024.0),
                AlertLevel.SUCCESS);
    }

    public void notifyBackupFailed(UUID backupId, String type, String error) {
        sendAlert("Backup FAILED [" + type.toUpperCase() + "]",
                "Backup ID: " + backupId + "\nError: " + error,
                AlertLevel.ERROR);
    }

    public void notifyRestoreCompleted(UUID restoreId, UUID backupId, long durationMs) {
        sendAlert("Restore Completed",
                String.format("Restore ID: %s%nBackup ID: %s%nDuration: %.2fs",
                        restoreId, backupId, durationMs / 1000.0),
                AlertLevel.SUCCESS);
    }

    public void notifyRestoreFailed(UUID restoreId, String error) {
        sendAlert("Restore FAILED",
                "Restore ID: " + restoreId + "\nError: " + error,
                AlertLevel.ERROR);
    }

    private String emoji(AlertLevel level) {
        return switch (level) {
            case INFO -> "ℹ️";
            case WARNING -> "⚠️";
            case ERROR -> "🚨";
            case SUCCESS -> "✅";
        };
    }

    private String buildHtml(String subject, String body, AlertLevel level) {
        String color = switch (level) {
            case ERROR -> "#dc2626";
            case WARNING -> "#d97706";
            case SUCCESS -> "#16a34a";
            default -> "#2563eb";
        };
        return """
            <div style="font-family:Arial,sans-serif;max-width:600px">
              <h2 style="color:%s">%s %s</h2>
              <pre style="background:#f3f4f6;padding:16px;border-radius:8px;white-space:pre-wrap">%s</pre>
              <p style="color:#6b7280;font-size:12px">Sent by Disaster Recovery System</p>
            </div>
            """.formatted(color, emoji(level), subject, body);
    }
}
