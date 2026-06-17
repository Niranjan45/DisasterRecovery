# 🛡️ Disaster Recovery & Backup System — Spring Boot

Enterprise-grade disaster recovery and backup system built with **Spring Boot 3**, **PostgreSQL**, **AWS S3**, and **Quartz Scheduler**. Ensures zero/low data loss with quick, consistent recovery across services.

---

## 📐 Architecture Overview

```
┌──────────────────────────────────────────────────────────────┐
│                  Spring Boot App (port 8080)                  │
│                                                              │
│  POST /backup/start     GET /backup/status/{id}              │
│  GET  /backup/list      DELETE /backup/{id}                  │
│  POST /restore/{id}     GET /restore/status/{id}             │
│  GET  /health           GET /swagger-ui.html                 │
└────────────────────────┬─────────────────────────────────────┘
                         │
          ┌──────────────┴──────────────┐
          │                             │
   ┌──────▼──────┐               ┌──────▼──────┐
   │   Backup    │               │   Restore   │
   │   Service   │               │   Service   │
   └──────┬──────┘               └──────┬──────┘
          │                             │
          ▼                             ▼
   ┌────────────┐              ┌─────────────────┐
   │ PostgreSQL │              │   S3 Primary    │
   │  pg_dump   │─────────────▶│   (us-east-1)   │
   └────────────┘              └────────┬────────┘
                                        │ replicate
                               ┌────────▼────────┐
                               │  S3 Secondary   │
                               │   (us-west-2)   │
                               └─────────────────┘
```

---

## 🎯 RPO / RTO Targets

| Metric | Target | Description |
|--------|--------|-------------|
| **RPO** | ≤ 60 min | Max acceptable data loss window |
| **RTO** | ≤ 240 min | Max acceptable recovery time |

---

## 📁 Project Structure

```
dr-backup-springboot/
├── src/
│   ├── main/
│   │   ├── java/com/drbackup/
│   │   │   ├── DisasterRecoveryApplication.java   ← Entry point
│   │   │   ├── config/
│   │   │   │   ├── AsyncConfig.java               ← Thread pools
│   │   │   │   ├── AwsS3Config.java               ← S3 clients (primary + secondary)
│   │   │   │   ├── BackupProperties.java           ← Config binding
│   │   │   │   └── OpenApiConfig.java              ← Swagger
│   │   │   ├── controller/
│   │   │   │   ├── BackupController.java           ← POST /backup/start etc.
│   │   │   │   ├── RestoreController.java          ← POST /restore/{id} etc.
│   │   │   │   └── HealthController.java           ← GET /health
│   │   │   ├── dto/
│   │   │   │   ├── BackupRequest.java
│   │   │   │   ├── BackupResponse.java
│   │   │   │   ├── RestoreRequest.java
│   │   │   │   ├── RestoreResponse.java
│   │   │   │   └── ApiResponse.java
│   │   │   ├── entity/
│   │   │   │   ├── BackupMetadata.java             ← backup_metadata table
│   │   │   │   └── RestoreLog.java                 ← restore_logs table
│   │   │   ├── enums/
│   │   │   │   ├── BackupType.java                 ← FULL | INCREMENTAL | DIFFERENTIAL
│   │   │   │   ├── BackupCategory.java             ← DATABASE | FILES | COMBINED
│   │   │   │   ├── BackupStatus.java               ← PENDING | IN_PROGRESS | COMPLETED | FAILED
│   │   │   │   ├── RestoreStatus.java
│   │   │   │   └── RestoreType.java                ← FULL | PARTIAL | DATABASE_ONLY | FILES_ONLY
│   │   │   ├── exception/
│   │   │   │   ├── GlobalExceptionHandler.java
│   │   │   │   ├── ResourceNotFoundException.java
│   │   │   │   └── ValidationException.java
│   │   │   ├── job/
│   │   │   │   └── BackupSchedulerJob.java         ← Quartz cron jobs
│   │   │   ├── repository/
│   │   │   │   ├── BackupMetadataRepository.java
│   │   │   │   └── RestoreLogRepository.java
│   │   │   ├── service/
│   │   │   │   ├── BackupService.java              ← Interface
│   │   │   │   ├── RestoreService.java             ← Interface
│   │   │   │   ├── S3StorageService.java           ← Multi-region S3 upload/download
│   │   │   │   ├── NotificationService.java        ← Email alerts
│   │   │   │   └── impl/
│   │   │   │       ├── BackupServiceImpl.java      ← Core backup pipeline
│   │   │   │       └── RestoreServiceImpl.java     ← Core restore pipeline
│   │   │   └── util/
│   │   │       ├── ChecksumUtil.java               ← SHA-256 checksum
│   │   │       ├── CompressionUtil.java            ← GZIP + tar.gz
│   │   │       └── EncryptionUtil.java             ← AES-256-CBC
│   │   └── resources/
│   │       ├── application.yml
│   │       └── application-test.yml
│   └── test/java/com/drbackup/
│       ├── BackupServiceTest.java
│       ├── RestoreServiceTest.java
│       ├── BackupControllerIntegrationTest.java
│       ├── ChecksumUtilTest.java
│       └── EncryptionUtilTest.java
├── scripts/
│   ├── db_backup.sh                               ← Shell-based pg_dump backup
│   ├── db_restore.sh                              ← Shell-based pg_restore
│   └── simulate_failure.sh                        ← Disaster simulation tests
├── Dockerfile
├── docker-compose.yml
├── .env.example
├── pom.xml
└── README.md
```

---

## 🚀 Quick Start

### Prerequisites
- Java 17+
- Maven 3.9+
- Docker & Docker Compose
- PostgreSQL 14+ (or use Docker)
- AWS account (or LocalStack for local dev)

### 1. Clone and configure
```bash
git clone <repo-url>
cd dr-backup-springboot
cp .env.example .env
# Fill in your values in .env
```

### 2. Run with Docker (recommended)
```bash
docker-compose up -d
```
This starts PostgreSQL, LocalStack (mock S3), and the app.

### 3. Run locally (without Docker)
```bash
# Start PostgreSQL separately, then:
mvn spring-boot:run
```

### 4. Verify it's running
```bash
curl http://localhost:8080/health
# Open Swagger UI: http://localhost:8080/swagger-ui.html
```

---

## 📡 API Reference

### Backup Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/backup/start` | Start a backup (async) |
| `GET` | `/backup/list` | List backups (paginated) |
| `GET` | `/backup/status/{id}` | Get backup status |
| `DELETE` | `/backup/{id}` | Delete a backup |
| `POST` | `/backup/retention/enforce` | Run retention cleanup |

#### Start Backup — Request Body
```json
{
  "type": "FULL",
  "category": "DATABASE"
}
```
```json
{
  "type": "FULL",
  "category": "FILES",
  "sourceDir": "/app/uploads"
}
```

#### Backup Types
| Type | Description |
|------|-------------|
| `FULL` | Complete database/file backup |
| `INCREMENTAL` | Changes since last backup |
| `DIFFERENTIAL` | Changes since last FULL backup |

---

### Restore Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/restore/{backupId}` | Start restore (async) |
| `GET` | `/restore/list` | List restores (paginated) |
| `GET` | `/restore/status/{id}` | Get restore status |

#### Start Restore — Request Body
```json
{
  "restoreType": "FULL",
  "restoredBy": "admin"
}
```
```json
{
  "restoreType": "PARTIAL",
  "tables": ["users", "orders", "products"]
}
```
```json
{
  "restoreType": "FILES_ONLY",
  "targetDir": "/tmp/restored-files"
}
```

#### Restore Types
| Type | Description |
|------|-------------|
| `FULL` | Restore entire database |
| `PARTIAL` | Restore specific tables only |
| `DATABASE_ONLY` | Restore DB from combined backup |
| `FILES_ONLY` | Restore files only |

---

## 📅 Backup Schedule (Quartz Cron)

| Job | Default Schedule | Description |
|-----|-----------------|-------------|
| Full Backup | `0 0 2 * * ?` | 2:00 AM daily |
| Incremental | `0 0 */6 * * ?` | Every 6 hours |
| Differential | `0 0 4 ? * SUN` | 4:00 AM Sunday |
| Retention Cleanup | `0 0 3 * * ?` | 3:00 AM daily |

Override in `.env` or `application.yml`.

---

## 🔒 Security Features

| Feature | Implementation |
|---------|---------------|
| **Encryption** | AES-256-CBC with random IV per backup |
| **Compression** | GZIP before encryption |
| **Integrity** | SHA-256 checksum per backup |
| **Multi-region** | Parallel replication to secondary S3 |
| **Retention** | Auto-expiry (default 30 days) |
| **Retry** | Resilience4j with exponential backoff |

---

## 🗄️ Database Schema

### `backup_metadata`
| Column | Type | Description |
|--------|------|-------------|
| `id` | UUID | Primary key |
| `type` | ENUM | FULL / INCREMENTAL / DIFFERENTIAL |
| `category` | ENUM | DATABASE / FILES / COMBINED |
| `timestamp` | TIMESTAMPTZ | Backup creation time |
| `location` | VARCHAR(1024) | S3 URI or local path |
| `status` | ENUM | PENDING / IN_PROGRESS / COMPLETED / FAILED |
| `size_bytes` | BIGINT | Backup file size |
| `checksum` | VARCHAR(64) | SHA-256 hash |
| `encrypted` | BOOLEAN | Encryption applied |
| `compressed` | BOOLEAN | Compression applied |
| `parent_backup_id` | UUID | For incremental backups |
| `retention_expires_at` | TIMESTAMPTZ | Auto-expiry date |
| `duration_ms` | BIGINT | Total backup duration |
| `error_message` | TEXT | Failure details |

### `restore_logs`
| Column | Type | Description |
|--------|------|-------------|
| `id` | UUID | Primary key |
| `backup_id` | UUID | FK → backup_metadata |
| `status` | ENUM | PENDING / IN_PROGRESS / COMPLETED / FAILED |
| `restore_type` | ENUM | FULL / PARTIAL / DATABASE_ONLY / FILES_ONLY |
| `started_at` | TIMESTAMPTZ | Restore start time |
| `completed_at` | TIMESTAMPTZ | Restore end time |
| `duration_ms` | BIGINT | Duration in ms |
| `checksum_validated` | BOOLEAN | Integrity check result |
| `files_restored` | INT | File count (file restores) |
| `error_message` | TEXT | Failure details |

---

## 🧪 Running Tests

```bash
# All tests
mvn test

# Specific test class
mvn test -Dtest=BackupServiceTest
mvn test -Dtest=EncryptionUtilTest
mvn test -Dtest=BackupControllerIntegrationTest
```

---

## 🔥 Failure Simulation

```bash
chmod +x scripts/*.sh

# Simulate DB crash → auto-recovery
./scripts/simulate_failure.sh db_crash

# Simulate file loss
./scripts/simulate_failure.sh file_loss

# Test corruption detection
./scripts/simulate_failure.sh corruption

# Test network/S3 failure handling
./scripts/simulate_failure.sh network
```

---

## 🛠️ Manual Backup/Restore (Shell Scripts)

```bash
# Full database backup
./scripts/db_backup.sh full

# Incremental backup
./scripts/db_backup.sh incremental

# Restore from S3
./scripts/db_restore.sh s3://dr-backup-primary/backups/full/20240101_120000/full_db.enc

# Restore from local file
./scripts/db_restore.sh /tmp/backups/full_db_20240101_120000.enc mydb
```

---

## 📊 Monitoring

```bash
# Health + DR metrics
curl http://localhost:8080/health

# Spring Boot Actuator
curl http://localhost:8080/actuator/health
curl http://localhost:8080/actuator/metrics
```

---

## 🏗️ Day-by-Day Implementation Guide

| Day | Focus | Key Components |
|-----|-------|---------------|
| **Day 1** | Architecture | Entities, Repos, Config, `application.yml` |
| **Day 2** | DB Backup | `BackupServiceImpl`, `db_backup.sh`, `BackupSchedulerJob` |
| **Day 3** | File Backup | `fileBackup` in `BackupServiceImpl`, `ChecksumUtil`, `CompressionUtil` |
| **Day 4** | Restore | `RestoreServiceImpl`, `db_restore.sh`, partial restore support |
| **Day 5** | Failure Handling | `simulate_failure.sh`, Resilience4j retry, `NotificationService` |
| **Day 6** | Optimization | `EncryptionUtil`, `CompressionUtil`, `AsyncConfig` parallel processing |

---

## 📦 Dependencies Summary

| Dependency | Purpose |
|-----------|---------|
| `spring-boot-starter-web` | REST API |
| `spring-boot-starter-data-jpa` | ORM + PostgreSQL |
| `spring-boot-starter-validation` | Bean validation |
| `spring-boot-starter-quartz` | Cron job scheduling |
| `spring-boot-starter-mail` | Email alerts |
| `spring-boot-starter-actuator` | Health metrics |
| `aws-sdk-v2 (s3)` | S3 upload/download |
| `aws-sdk-v2 (s3-transfer-manager)` | Multipart transfers |
| `resilience4j-spring-boot3` | Retry + circuit breaker |
| `springdoc-openapi` | Swagger UI |
| `lombok` | Boilerplate reduction |
| `postgresql` | JDBC driver |
| `h2` | In-memory DB for tests |
