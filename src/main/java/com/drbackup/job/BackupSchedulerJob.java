package com.drbackup.job;

import com.drbackup.service.BackupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.quartz.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.quartz.QuartzJobBean;

@Slf4j
@Configuration
public class BackupSchedulerJob {

    // ── Full Backup Job ───────────────────────────────────────

    public static class FullBackupJob extends QuartzJobBean {
        private BackupService backupService;
        public void setBackupService(BackupService backupService) { this.backupService = backupService; }

        @Override
        protected void executeInternal(JobExecutionContext context) {
            log.info("⏰ Scheduled FULL backup triggered");
            backupService.runFullBackup()
                    .exceptionally(ex -> { log.error("Scheduled full backup failed: {}", ex.getMessage()); return null; });
        }
    }

    // ── Incremental Backup Job ────────────────────────────────

    public static class IncrementalBackupJob extends QuartzJobBean {
        private BackupService backupService;
        public void setBackupService(BackupService backupService) { this.backupService = backupService; }

        @Override
        protected void executeInternal(JobExecutionContext context) {
            log.info("⏰ Scheduled INCREMENTAL backup triggered");
            backupService.runIncrementalBackup()
                    .exceptionally(ex -> { log.error("Scheduled incremental backup failed: {}", ex.getMessage()); return null; });
        }
    }

    // ── Differential Backup Job ───────────────────────────────

    public static class DifferentialBackupJob extends QuartzJobBean {
        private BackupService backupService;
        public void setBackupService(BackupService backupService) { this.backupService = backupService; }

        @Override
        protected void executeInternal(JobExecutionContext context) {
            log.info("⏰ Scheduled DIFFERENTIAL backup triggered");
            backupService.runDifferentialBackup()
                    .exceptionally(ex -> { log.error("Scheduled differential backup failed: {}", ex.getMessage()); return null; });
        }
    }

    // ── Retention Cleanup Job ─────────────────────────────────

    public static class RetentionCleanupJob extends QuartzJobBean {
        private BackupService backupService;
        public void setBackupService(BackupService backupService) { this.backupService = backupService; }

        @Override
        protected void executeInternal(JobExecutionContext context) {
            log.info("🧹 Scheduled retention cleanup triggered");
            int deleted = backupService.enforceRetentionPolicy();
            log.info("Retention: deleted {} expired backups", deleted);
        }
    }

    // ── Quartz Job + Trigger Beans ────────────────────────────

    @Value("${schedule.full-backup:0 0 2 * * ?}")
    private String fullBackupCron;

    @Value("${schedule.incremental-backup:0 0 */6 * * ?}")
    private String incrementalCron;

    @Value("${schedule.differential-backup:0 0 4 ? * SUN}")
    private String differentialCron;

    @Value("${schedule.retention-cleanup:0 0 3 * * ?}")
    private String retentionCron;

    @Bean
    public JobDetail fullBackupJobDetail() {
        return JobBuilder.newJob(FullBackupJob.class)
                .withIdentity("fullBackupJob")
                .storeDurably()
                .build();
    }

    @Bean
    public Trigger fullBackupTrigger(JobDetail fullBackupJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(fullBackupJobDetail)
                .withIdentity("fullBackupTrigger")
                .withSchedule(CronScheduleBuilder.cronSchedule(fullBackupCron))
                .build();
    }

    @Bean
    public JobDetail incrementalBackupJobDetail() {
        return JobBuilder.newJob(IncrementalBackupJob.class)
                .withIdentity("incrementalBackupJob")
                .storeDurably()
                .build();
    }

    @Bean
    public Trigger incrementalBackupTrigger(JobDetail incrementalBackupJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(incrementalBackupJobDetail)
                .withIdentity("incrementalBackupTrigger")
                .withSchedule(CronScheduleBuilder.cronSchedule(incrementalCron))
                .build();
    }

    @Bean
    public JobDetail differentialBackupJobDetail() {
        return JobBuilder.newJob(DifferentialBackupJob.class)
                .withIdentity("differentialBackupJob")
                .storeDurably()
                .build();
    }

    @Bean
    public Trigger differentialBackupTrigger(JobDetail differentialBackupJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(differentialBackupJobDetail)
                .withIdentity("differentialBackupTrigger")
                .withSchedule(CronScheduleBuilder.cronSchedule(differentialCron))
                .build();
    }

    @Bean
    public JobDetail retentionCleanupJobDetail() {
        return JobBuilder.newJob(RetentionCleanupJob.class)
                .withIdentity("retentionCleanupJob")
                .storeDurably()
                .build();
    }

    @Bean
    public Trigger retentionCleanupTrigger(JobDetail retentionCleanupJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(retentionCleanupJobDetail)
                .withIdentity("retentionCleanupTrigger")
                .withSchedule(CronScheduleBuilder.cronSchedule(retentionCron))
                .build();
    }
}
