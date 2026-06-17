#!/usr/bin/env bash
# ══════════════════════════════════════════════════════════════
#  db_restore.sh — PostgreSQL Restore Script
#  Usage: ./scripts/db_restore.sh <s3_uri_or_local_path> [target_db]
# ══════════════════════════════════════════════════════════════
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENV_FILE="${SCRIPT_DIR}/../.env"
[ -f "${ENV_FILE}" ] && source "${ENV_FILE}"

BACKUP_SOURCE="${1:?Error: Provide backup path. Usage: $0 <s3_uri_or_local_path> [target_db]}"
TARGET_DB="${2:-${DB_NAME:?DB_NAME not set}}"
TIMESTAMP=$(date +"%Y%m%d_%H%M%S")
RESTORE_DIR="${BACKUP_LOCAL_PATH:-/tmp/backups}/restore_${TIMESTAMP}"
LOG_FILE="${RESTORE_DIR}/restore.log"

mkdir -p "${RESTORE_DIR}"
exec > >(tee -a "${LOG_FILE}") 2>&1

log()  { echo "[$(date '+%H:%M:%S')] $*"; }
ok()   { echo "[$(date '+%H:%M:%S')] ✅ $*"; }
fail() { echo "[$(date '+%H:%M:%S')] ❌ $*"; exit 1; }

echo "══════════════════════════════════════════════════"
echo " Disaster Recovery — DB Restore"
echo " Source   : ${BACKUP_SOURCE}"
echo " Target DB: ${TARGET_DB}"
echo " Started  : $(date)"
echo "══════════════════════════════════════════════════"

: "${DB_HOST:?DB_HOST not set}"
: "${DB_USER:?DB_USER not set}"
: "${DB_PASSWORD:?DB_PASSWORD not set}"
: "${BACKUP_ENCRYPTION_KEY:?BACKUP_ENCRYPTION_KEY not set}"

export PGPASSWORD="${DB_PASSWORD}"

ENCRYPTED_FILE="${RESTORE_DIR}/restore.enc"
COMPRESSED_FILE="${RESTORE_DIR}/restore.dump.gz"
DUMP_FILE="${RESTORE_DIR}/restore.dump"

# ── Step 1: Fetch backup ───────────────────────────────────────
log "[1/5] Fetching backup..."
if [[ "${BACKUP_SOURCE}" == s3://* ]]; then
  aws s3 cp "${BACKUP_SOURCE}" "${ENCRYPTED_FILE}"
  ok "Downloaded from S3"
else
  cp "${BACKUP_SOURCE}" "${ENCRYPTED_FILE}"
  ok "Copied from local path"
fi

# ── Step 2: Verify checksum ────────────────────────────────────
CHECKSUM_URI="${BACKUP_SOURCE%.enc}.sha256"
if [[ "${BACKUP_SOURCE}" == s3://* ]] && aws s3 ls "${CHECKSUM_URI}" &>/dev/null 2>&1; then
  log "[2/5] Verifying checksum..."
  aws s3 cp "${CHECKSUM_URI}" "${RESTORE_DIR}/expected.sha256"
  EXPECTED=$(awk '{print $1}' "${RESTORE_DIR}/expected.sha256")
  ACTUAL=$(sha256sum "${ENCRYPTED_FILE}" | awk '{print $1}')
  if [ "${EXPECTED}" != "${ACTUAL}" ]; then
    fail "Checksum mismatch! Expected=${EXPECTED} Actual=${ACTUAL}. Aborting."
  fi
  ok "Checksum verified: ${ACTUAL}"
else
  log "[2/5] No checksum file found — skipping verification"
fi

# ── Step 3: Decrypt ────────────────────────────────────────────
log "[3/5] Decrypting..."
openssl enc -d -aes-256-cbc -pbkdf2 \
  -in  "${ENCRYPTED_FILE}" \
  -out "${COMPRESSED_FILE}" \
  -pass "pass:${BACKUP_ENCRYPTION_KEY}"
rm -f "${ENCRYPTED_FILE}"
ok "Decrypted"

# ── Step 4: Decompress ─────────────────────────────────────────
log "[4/5] Decompressing..."
gunzip -c "${COMPRESSED_FILE}" > "${DUMP_FILE}"
rm -f "${COMPRESSED_FILE}"
ok "Decompressed: $(du -sh "${DUMP_FILE}" | cut -f1)"

# ── Step 5: Restore ────────────────────────────────────────────
log "[5/5] Restoring to '${TARGET_DB}'..."
pg_restore \
  -h "${DB_HOST}" \
  -p "${DB_PORT:-5432}" \
  -U "${DB_USER}" \
  -d "${TARGET_DB}" \
  --clean \
  --if-exists \
  -Fc \
  "${DUMP_FILE}"

rm -rf "${RESTORE_DIR}"

echo "══════════════════════════════════════════════════"
echo " ✅ Restore completed to '${TARGET_DB}'"
echo "    Duration : $((SECONDS))s"
echo "══════════════════════════════════════════════════"
