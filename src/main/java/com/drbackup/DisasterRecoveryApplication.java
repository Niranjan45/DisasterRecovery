package com.drbackup;

import com.drbackup.config.BackupProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@Slf4j
@SpringBootApplication
@EnableAsync
@EnableScheduling
@EnableConfigurationProperties(BackupProperties.class)
public class DisasterRecoveryApplication {

    public static void main(String[] args) {
        ApplicationContext ctx = SpringApplication.run(DisasterRecoveryApplication.class, args);
        BackupProperties props = ctx.getBean(BackupProperties.class);
        log.info("🚀 Disaster Recovery System started");
        log.info("📋 RPO Target : {} minutes", props.getRpoTargetMinutes());
        log.info("⚡ RTO Target : {} minutes", props.getRtoTargetMinutes());
        log.info("🗂  Local Path : {}", props.getLocalPath());
        log.info("🔐 Encryption : {}", props.isEncryptionEnabled());
        log.info("📦 Compression: {}", props.isCompressionEnabled());
        log.info("📖 Swagger UI : http://localhost:8080/swagger-ui.html");
    }
}
