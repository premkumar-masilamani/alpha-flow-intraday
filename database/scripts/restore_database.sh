#!/bin/bash
set -euo pipefail

: "${POSTGRES_DB:?POSTGRES_DB is not set}"
: "${POSTGRES_USER:?POSTGRES_USER is not set}"
: "${POSTGRES_PASSWORD:?POSTGRES_PASSWORD is not set}"
: "${DOCKER_NETWORK_NAME:?DOCKER_NETWORK_NAME is not set}"
: "${DOCKER_IMAGE_POSTGRES:?DOCKER_IMAGE_POSTGRES is not set}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DATABASE_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
REPO_ROOT="$(cd "${DATABASE_DIR}/.." && pwd)"
BACKUP_DIR="${DATABASE_DIR}/backups"

TARGET_FILE=""
if [ -n "${BACKUP_FILE:-}" ]; then
    if [ -f "${BACKUP_FILE}" ]; then
        TARGET_FILE="${BACKUP_FILE}"
    elif [ -f "${REPO_ROOT}/${BACKUP_FILE}" ]; then
        TARGET_FILE="${REPO_ROOT}/${BACKUP_FILE}"
    else
        echo "Error: Specified BACKUP_FILE does not exist: ${BACKUP_FILE}" >&2
        exit 1
    fi
else
    if [ ! -d "${BACKUP_DIR}" ]; then
        echo "Error: Backup directory does not exist: ${BACKUP_DIR}" >&2
        exit 1
    fi
    LATEST_FILENAME="$(find "${BACKUP_DIR}" -maxdepth 1 -type f -name "${POSTGRES_DB}_*.dump" -exec basename {} \; | LC_ALL=C sort -r | head -n 1)"
    if [ -z "${LATEST_FILENAME}" ]; then
        echo "Error: No backup .dump files found in ${BACKUP_DIR}" >&2
        exit 1
    fi
    TARGET_FILE="${BACKUP_DIR}/${LATEST_FILENAME}"
fi

ABS_TARGET_FILE="$(cd "$(dirname "${TARGET_FILE}")" && pwd)/$(basename "${TARGET_FILE}")"

if [ "${FORCE:-0}" != "1" ]; then
    echo "You are about to overwrite all table data in '${POSTGRES_DB}' from:"
    echo "  ${ABS_TARGET_FILE}"
    printf "Are you sure you want to continue? (yes/no): "
    read -r ans
    if [ "${ans}" != "yes" ]; then
        echo "Aborted."
        exit 1
    fi
fi

echo "Restoring database '${POSTGRES_DB}' from ${ABS_TARGET_FILE}..."
docker run --rm \
    --network "${DOCKER_NETWORK_NAME}" \
    -v "${ABS_TARGET_FILE}:/tmp/restore.dump:ro" \
    -e "PGPASSWORD=${POSTGRES_PASSWORD}" \
    -e "POSTGRES_DB=${POSTGRES_DB}" \
    -e "POSTGRES_USER=${POSTGRES_USER}" \
    "${DOCKER_IMAGE_POSTGRES}" \
    bash -euo pipefail -c '
        psql -h "${POSTGRES_DB}" -U "${POSTGRES_USER}" -d "${POSTGRES_DB}" -v ON_ERROR_STOP=1 <<'\''SQL'\''
DO $$
DECLARE
    stmt text;
BEGIN
    SELECT '\''TRUNCATE TABLE '\'' || string_agg(format('\''%I.%I'\'', schemaname, tablename), '\'', '\'') || '\'' RESTART IDENTITY CASCADE'\''
    INTO stmt
    FROM pg_tables
    WHERE schemaname = '\''public'\''
      AND tablename <> '\''schema_migrations'\'';
    IF stmt IS NOT NULL THEN
        EXECUTE stmt;
    END IF;
END $$;
SQL
        pg_restore \
            -h "${POSTGRES_DB}" \
            -U "${POSTGRES_USER}" \
            -d "${POSTGRES_DB}" \
            --data-only \
            --disable-triggers \
            --no-owner \
            --no-privileges \
            --exit-on-error \
            /tmp/restore.dump
    '

echo "Database restore complete."
