#!/usr/bin/env bash
# ══════════════════════════════════════════════════════════════
#  db_backup.sh — PostgreSQL Backup Script
#  Usage: ./scripts/db_backup.sh [full|incremental|differential]
# ══════════════════════════════════════════════════════════════
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENV_FILE="${SCRIPT_DIR}/../.env"
[ -f "${ENV_FILE}" ] && source "${ENV_FILE}"

BACKUP_TYPE="${1:-full}"
TIMESTAMP=$(date +"%Y%m%d_%H%M%S")
BACKUP_DIR="${BACKUP_LOCAL_PATH:-/tmp/backups}"
LOG_DIR="${BACKUP_DIR}/logs"
LOG_FILE="${LOG_DIR}/backup_${TIMESTAMP}.log"

mkdir -p "${BACKUP_DIR}" "${LOG_DIR}"
exec > >(tee -a "${LOG_FILE}") 2>&1

log()  { echo "[$(date '+%H:%M:%S')] $*"; }
ok()   { echo "[$(date '+%H:%M:%S')] ✅ $*"; }
fail() { echo "[$(date '+%H:%M:%S')] ❌ $*"; exit 1; }

echo "══════════════════════════════════════════════════"
echo " Disaster Recovery — DB Backup"
echo " Type     : ${BACKUP_TYPE}"
echo " Started  : $(date)"
echo "══════════════════════════════════════════════════"

# ── Validate env ───────────────────────────────────────────────
: "${DB_HOST:?DB_HOST not set}"
: "${DB_NAME:?DB_NAME not set}"
: "${DB_USER:?DB_USER not set}"
: "${DB_PASSWORD:?DB_PASSWORD not set}"
: "${BACKUP_ENCRYPTION_KEY:?BACKUP_ENCRYPTION_KEY not set}"

export PGPASSWORD="${DB_PASSWORD}"

DUMP_FILE="${BACKUP_DIR}/${BACKUP_TYPE}_db_${TIMESTAMP}.dump"
COMPRESSED_FILE="${DUMP_FILE}.gz"
ENCRYPTED_FILE="${COMPRESSED_FILE}.enc"
CHECKSUM_FILE="${ENCRYPTED_FILE}.sha256"

# ── Step 1: Dump ───────────────────────────────────────────────
log "[1/4] Dumping database '${DB_NAME}'..."
pg_dump \
  -h "${DB_HOST}" \
  -p "${DB_PORT:-5432}" \
  -U "${DB_USER}" \
  -d "${DB_NAME}" \
  -Fc \
  -Z 0 \
  -f "${DUMP_FILE}"
ok "Dump created: $(du -sh "${DUMP_FILE}" | cut -f1)"

# ── Step 2: Compress ───────────────────────────────────────────
log "[2/4] Compressing..."
gzip -9 -c "${DUMP_FILE}" > "${COMPRESSED_FILE}"
rm -f "${DUMP_FILE}"
ok "Compressed: $(du -sh "${COMPRESSED_FILE}" | cut -f1)"

# ── Step 3: Encrypt ────────────────────────────────────────────
log "[3/4] Encrypting (AES-256-CBC)..."
openssl enc -aes-256-cbc -salt -pbkdf2 \
  -in  "${COMPRESSED_FILE}" \
  -out "${ENCRYPTED_FILE}" \
  -pass "pass:${BACKUP_ENCRYPTION_KEY}"
rm -f "${COMPRESSED_FILE}"
ok "Encrypted: $(du -sh "${ENCRYPTED_FILE}" | cut -f1)"

# ── Step 4: Checksum ───────────────────────────────────────────
log "[4/4] Computing checksum..."
sha256sum "${ENCRYPTED_FILE}" > "${CHECKSUM_FILE}"
CHECKSUM=$(awk '{print $1}' "${CHECKSUM_FILE}")
ok "SHA-256: ${CHECKSUM}"

# ── Step 5: Upload to S3 ───────────────────────────────────────
if command -v aws &>/dev/null && [ -n "${S3_PRIMARY_BUCKET:-}" ]; then
  log "[5/5] Uploading to S3 (primary + secondary)..."
  S3_KEY="backups/${BACKUP_TYPE}/${TIMESTAMP}/$(basename "${ENCRYPTED_FILE}")"
  S3_CHECKSUM_KEY="backups/${BACKUP_TYPE}/${TIMESTAMP}/$(basename "${CHECKSUM_FILE}")"

  aws s3 cp "${ENCRYPTED_FILE}"  "s3://${S3_PRIMARY_BUCKET}/${S3_KEY}"   --sse AES256
  aws s3 cp "${CHECKSUM_FILE}"   "s3://${S3_PRIMARY_BUCKET}/${S3_CHECKSUM_KEY}"

  # Replicate to secondary region
  if [ -n "${S3_SECONDARY_BUCKET:-}" ]; then
    aws s3 cp "${ENCRYPTED_FILE}" "s3://${S3_SECONDARY_BUCKET}/${S3_KEY}" \
      --region "${AWS_REGION_SECONDARY:-us-west-2}" --sse AES256 || \
      echo "⚠️  Secondary replication failed (non-fatal)"
  fi

  rm -f "${ENCRYPTED_FILE}" "${CHECKSUM_FILE}"
  ok "Uploaded: s3://${S3_PRIMARY_BUCKET}/${S3_KEY}"
else
  log "[5/5] AWS CLI not available — backup kept locally at ${ENCRYPTED_FILE}"
fi

echo "══════════════════════════════════════════════════"
echo " ✅ Backup completed: ${BACKUP_TYPE}"
echo "    Duration : $((SECONDS))s"
echo "    Log      : ${LOG_FILE}"
echo "══════════════════════════════════════════════════"
