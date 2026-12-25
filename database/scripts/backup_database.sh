#!/bin/bash
set -euo pipefail

: "${POSTGRES_DB:?POSTGRES_DB is not set}"
: "${POSTGRES_USER:?POSTGRES_USER is not set}"
: "${POSTGRES_PASSWORD:?POSTGRES_PASSWORD is not set}"
: "${DOCKER_NETWORK_NAME:?DOCKER_NETWORK_NAME is not set}"
: "${DOCKER_IMAGE_POSTGRES:?DOCKER_IMAGE_POSTGRES is not set}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DATABASE_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
BACKUP_DIR="${DATABASE_DIR}/backups"
MAX_BACKUPS=7

mkdir -p "${BACKUP_DIR}"

TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
FINAL_FILENAME="${POSTGRES_DB}_${TIMESTAMP}.dump"
TMP_FILENAME=".tmp_${FINAL_FILENAME}"
TMP_PATH="${BACKUP_DIR}/${TMP_FILENAME}"
FINAL_PATH="${BACKUP_DIR}/${FINAL_FILENAME}"

cleanup_tmp() {
    rm -f "${TMP_PATH}"
}
trap cleanup_tmp EXIT

echo "Exporting database '${POSTGRES_DB}' to ${FINAL_PATH}..."
docker run --rm \
    --network "${DOCKER_NETWORK_NAME}" \
    -v "${BACKUP_DIR}:/backups" \
    -e "PGPASSWORD=${POSTGRES_PASSWORD}" \
    "${DOCKER_IMAGE_POSTGRES}" \
    pg_dump \
        -h "${POSTGRES_DB}" \
        -U "${POSTGRES_USER}" \
        -d "${POSTGRES_DB}" \
        --format=custom \
        --data-only \
        --no-owner \
        --no-privileges \
        --exclude-table=schema_migrations \
        -f "/backups/${TMP_FILENAME}"

mv "${TMP_PATH}" "${FINAL_PATH}"
echo "Backup created: ${FINAL_PATH}"

# Retain only the last MAX_BACKUPS files in LC_ALL=C filename order.
mapfile_backups=()
while IFS= read -r fname; do
    [ -n "${fname}" ] && mapfile_backups+=("${fname}")
done < <(find "${BACKUP_DIR}" -maxdepth 1 -type f -name "${POSTGRES_DB}_*.dump" -exec basename {} \; | LC_ALL=C sort)

TOTAL="${#mapfile_backups[@]}"
if [ "${TOTAL}" -gt "${MAX_BACKUPS}" ]; then
    PRUNE_COUNT=$((TOTAL - MAX_BACKUPS))
    for ((i = 0; i < PRUNE_COUNT; i++)); do
        OLD_FILE="${BACKUP_DIR}/${mapfile_backups[$i]}"
        rm -f "${OLD_FILE}"
        echo "Pruned old backup: ${OLD_FILE}"
    done
fi

echo "Backup complete. Retained $((TOTAL > MAX_BACKUPS ? MAX_BACKUPS : TOTAL)) backup(s) in ${BACKUP_DIR}."
