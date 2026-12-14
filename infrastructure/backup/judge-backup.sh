#!/usr/bin/env bash
# Off-host backup of the app host: PostgreSQL logical dump + incremental mirror of the MinIO
# source bucket to OCI Object Storage (S3-compatible API). Run every 15 minutes by
# judge-backup.timer => RPO <= 15 min for grades/submissions metadata; sources are mirrored on
# the same schedule. Redis is NOT backed up: it is a delivery queue, and PostgreSQL's outbox
# re-publishes anything that was not yet acknowledged (infrastructure/operations/replay-outbox.sql).
#
# Needs in infrastructure/docker/.env: POSTGRES_USER, POSTGRES_DB, MINIO_ROOT_USER,
# MINIO_ROOT_PASSWORD, S3_BUCKET, OCI_S3_ENDPOINT, OCI_S3_ACCESS_KEY, OCI_S3_SECRET_KEY,
# OCI_BACKUP_BUCKET (terraform output backup_bucket), OCI_S3_REGION.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$ROOT/docker/.env}"
LOCAL_DIR="${BACKUP_DIR:-/opt/judge/backup}"
KEEP_LOCAL_DAYS="${KEEP_LOCAL_DAYS:-2}"
set -a; . "$ENV_FILE"; set +a
: "${OCI_S3_ENDPOINT:?}" "${OCI_S3_ACCESS_KEY:?}" "${OCI_S3_SECRET_KEY:?}" "${OCI_BACKUP_BUCKET:?}"

COMPOSE=(docker compose --env-file "$ENV_FILE" -f "$ROOT/docker/compose.yml")
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$LOCAL_DIR"
dump="$LOCAL_DIR/postgres-$stamp.dump"

started=$SECONDS
"${COMPOSE[@]}" exec -T postgres pg_dump -U "$POSTGRES_USER" -d "${POSTGRES_DB:-online_judge}" \
  --format=custom --compress=6 --no-owner > "$dump.partial"
mv "$dump.partial" "$dump"
(cd "$LOCAL_DIR" && sha256sum "$(basename "$dump")" > "$(basename "$dump").sha256")

network="$("${COMPOSE[@]}" ps -q minio | xargs docker inspect --format '{{range $k, $v := .NetworkSettings.Networks}}{{$k}}{{end}}')"
mc=(docker run --rm --network "$network" -v "$LOCAL_DIR:/backup:ro"
    -e "MC_HOST_local=http://${MINIO_ROOT_USER}:${MINIO_ROOT_PASSWORD}@minio:9000"
    -e "MC_HOST_oci=https://${OCI_S3_ACCESS_KEY}:${OCI_S3_SECRET_KEY}@${OCI_S3_ENDPOINT#https://}"
    -e "MC_REGION=${OCI_S3_REGION:-eu-frankfurt-1}"
    online-judge-minio-client:RELEASE.2025-08-13T08-35-41Z)

"${mc[@]}" cp "/backup/$(basename "$dump")" "/backup/$(basename "$dump").sha256" "oci/$OCI_BACKUP_BUCKET/postgres/"
# Incremental: only new/changed source objects are copied; nothing is deleted on the backup side.
"${mc[@]}" mirror --overwrite "local/${S3_BUCKET:-judge-private}" "oci/$OCI_BACKUP_BUCKET/minio/"

find "$LOCAL_DIR" -name 'postgres-*.dump*' -mtime "+$KEEP_LOCAL_DAYS" -delete
date -u +%s > "$LOCAL_DIR/last-success"
echo "backup $stamp ok in $((SECONDS - started)) s ($(du -h "$dump" | cut -f1))"
