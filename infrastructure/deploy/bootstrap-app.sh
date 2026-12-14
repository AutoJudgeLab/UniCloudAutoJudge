#!/usr/bin/env bash
# First start of the app host (after terraform apply and copying infrastructure/docker/.env).
#   SPLIT_HOSTS=1 APP_PRIVATE_IP=10.30.1.x ./bootstrap-app.sh
set -euo pipefail
cd "$(dirname "$0")/../docker"
files=(-f compose.yml -f compose.web.yml -f compose.web-production.yml -f compose.prod.yml)
[[ "${SPLIT_HOSTS:-0}" == 1 ]] && files+=(-f compose.split-hosts.yml)
docker compose --env-file .env "${files[@]}" up -d --wait postgres redis minio
docker compose --env-file .env "${files[@]}" --profile storage-init run --rm --build minio-init
docker compose --env-file .env "${files[@]}" --profile api --profile web up -d --build --wait
docker compose --env-file .env -f ../monitoring/compose.monitoring.yml up -d || echo "monitoring not started"
echo "App host is up. Next: install infrastructure/backup/judge-backup.timer"
