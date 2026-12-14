#!/usr/bin/env bash
# Creates a ready-to-use .env for a single test VM (Portal staging login, worker on the same host).
#   infrastructure/deploy/generate-env.sh [portal-admin-subject]
# Every password is random and generated on the VM; nothing secret is printed.
set -euo pipefail
cd "$(dirname "$0")/../.."
if [[ -e .env ]]; then
  echo ".env already exists; remove it first if you really want new secrets (the database keeps the old ones)." >&2
  exit 1
fi
rand() { openssl rand -hex "$1"; }
cp .env.example .env
set_value() {
  local key="$1" value="$2"
  if grep -q "^${key}=" .env; then
    sed -i "s|^${key}=.*|${key}=${value}|" .env
  else
    printf '%s=%s\n' "$key" "$value" >> .env
  fi
}
set_value POSTGRES_PASSWORD "$(rand 24)"
set_value REDIS_PASSWORD "$(rand 24)"
set_value MINIO_ROOT_USER "judgeadmin"
set_value MINIO_ROOT_PASSWORD "$(rand 24)"
set_value S3_ACCESS_KEY "judgeapp$(rand 4)"
set_value S3_SECRET_KEY "$(rand 24)"
set_value AUTHENTICATION_MODE "portal"
set_value PORTAL_LOGIN_SUCCESS_PATH "/assignments"
set_value WORKER_TRANSPORT_ENABLED "true"
set_value JUDGE_WORKER_TOKEN "$(rand 32)"
set_value METRICS_SCRAPE_TOKEN "$(rand 32)"
set_value GRAFANA_ADMIN_PASSWORD "$(rand 12)"
# Light test setup: four languages whose sandbox images are pulled by setup-test-vm.sh.
set_value S3_ALLOWED_EXTENSIONS "java,py,c,cpp"
set_value WORKER_LANGUAGES "JAVA,PYTHON,C,CPP"
if [[ -n "${1:-}" ]]; then set_value PORTAL_ADMIN_SUBJECTS "$1"; fi
chmod 600 .env
echo ".env created (mode 600). Portal admin subjects: $(grep '^PORTAL_ADMIN_SUBJECTS=' .env | cut -d= -f2)"
