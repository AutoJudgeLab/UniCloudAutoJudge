#!/usr/bin/env bash
# Disaster recovery: restore PostgreSQL and the MinIO source bucket from OCI Object Storage.
#   ./judge-restore.sh postgres-20261214T215900Z.dump      # a specific dump
#   ./judge-restore.sh latest
# Run on a freshly provisioned app host (terraform apply + bootstrap-app.sh) BEFORE students
# submit again. Time every step: the total is the measured RTO (target <= 30 min, docs/disaster-recovery.md).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$ROOT/docker/.env}"
set -a; . "$ENV_FILE"; set +a
COMPOSE=(docker compose --env-file "$ENV_FILE" -f "$ROOT/docker/compose.yml")
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
started=$SECONDS

network="$("${COMPOSE[@]}" ps -q minio | xargs docker inspect --format '{{range $k, $v := .NetworkSettings.Networks}}{{$k}}{{end}}')"
mc=(docker run --rm --network "$network" -v "$WORK:/work"
    -e "MC_HOST_local=http://${MINIO_ROOT_USER}:${MINIO_ROOT_PASSWORD}@minio:9000"
    -e "MC_HOST_oci=https://${OCI_S3_ACCESS_KEY}:${OCI_S3_SECRET_KEY}@${OCI_S3_ENDPOINT#https://}"
    online-judge-minio-client:RELEASE.2025-08-13T08-35-41Z)

name="${1:?dump name or 'latest'}"
if [[ "$name" == latest ]]; then
  name="$("${mc[@]}" ls --json "oci/$OCI_BACKUP_BUCKET/postgres/" | grep -o '"key":"postgres-[^"]*\.dump"' | cut -d'"' -f4 | sort | tail -1)"
fi
echo "Restoring $name"
"${mc[@]}" cp "oci/$OCI_BACKUP_BUCKET/postgres/$name" "oci/$OCI_BACKUP_BUCKET/postgres/$name.sha256" /work/
(cd "$WORK" && sha256sum -c "$name.sha256")

# Stop writers, restore into an empty database, start again. Flyway validates the schema on start.
"${COMPOSE[@]}" --profile api stop judge-api judge-api-b 2>/dev/null || true
"${COMPOSE[@]}" exec -T postgres dropdb -U "$POSTGRES_USER" --if-exists "${POSTGRES_DB:-online_judge}"
"${COMPOSE[@]}" exec -T postgres createdb -U "$POSTGRES_USER" "${POSTGRES_DB:-online_judge}"
"${COMPOSE[@]}" exec -T postgres pg_restore -U "$POSTGRES_USER" -d "${POSTGRES_DB:-online_judge}" --no-owner --exit-on-error < "$WORK/$name"
echo "database restored after $((SECONDS - started)) s"

"${mc[@]}" mirror --overwrite "oci/$OCI_BACKUP_BUCKET/minio/" "local/${S3_BUCKET:-judge-private}"
echo "sources restored after $((SECONDS - started)) s"

cat <<MSG
Next steps (see docs/disaster-recovery.md):
  1. start the API (rolling-deploy.sh or bootstrap-app.sh); PENDING/RUNNING submissions are
     re-queued by the outbox and worker recovery (EvaluationRecovery) automatically;
  2. run infrastructure/backup/verify-restore.sql and compare counts with the last report;
  3. record the total time as the measured RTO.
MSG
