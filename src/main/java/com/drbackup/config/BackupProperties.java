package com.drbackup.config;


import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "backup")
@Getter
@Setter
public class BackupProperties {

    /** Primary local directory where backups are stored */
    private String localPath = "/tmp/backups";

    /** Secondary local directory — acts as local DR replica */
    private String secondaryPath = "/tmp/backups-secondary";

    private int retentionDays = 30;
    private String encryptionKey;
    private boolean compressionEnabled = true;
    private boolean encryptionEnabled = true;
    private int rpoTargetMinutes = 60;
    private int rtoTargetMinutes = 240;
}
