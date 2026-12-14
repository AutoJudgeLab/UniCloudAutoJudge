#!/usr/bin/env bash
# Zero-downtime deploy of the API replicas on the app host.
#
#   JUDGE_API_IMAGE=ghcr.io/autojudgelab/judge-api:<sha> ./rolling-deploy.sh
#
# Replicas are replaced one at a time. Caddy (Caddyfile.ha) health-checks both and retries the
# dial on the other one, so the public endpoint keeps accepting submissions. Flyway migrations run
# when the first new replica starts; they must stay backward compatible with the previous version
# (expand/contract) because the old replica keeps serving until it is replaced.
set -euo pipefail

cd "$(dirname "$0")/../docker"
ENV_FILE="${ENV_FILE:-.env}"
COMPOSE=(docker compose --env-file "$ENV_FILE" -f compose.yml -f compose.web.yml -f compose.web-production.yml -f compose.prod.yml --profile api --profile web)
REPLICAS=(judge-api judge-api-b)
TIMEOUT="${HEALTH_TIMEOUT:-180}"

wait_healthy() {
  local service="$1" deadline=$((SECONDS + TIMEOUT)) id status
  id="$("${COMPOSE[@]}" ps -q "$service")"
  while (( SECONDS < deadline )); do
    status="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$id" 2>/dev/null || echo missing)"
    [[ "$status" == healthy ]] && return 0
    [[ "$status" == unhealthy || "$status" == exited ]] && break
    sleep 3
  done
  echo "ERROR: $service is $status after ${TIMEOUT}s" >&2
  return 1
}

echo "Pulling ${JUDGE_API_IMAGE:-<compose default>}"
"${COMPOSE[@]}" pull "${REPLICAS[@]}" judge-web || true

for service in "${REPLICAS[@]}"; do
  previous="$("${COMPOSE[@]}" images -q "$service" 2>/dev/null | head -1 || true)"
  echo "Replacing $service"
  "${COMPOSE[@]}" up -d --no-deps --force-recreate "$service"
  if ! wait_healthy "$service"; then
    echo "Rollback: $service stays on the previous image ($previous); the other replica was not touched." >&2
    if [[ -n "$previous" ]]; then
      JUDGE_API_IMAGE="$previous" "${COMPOSE[@]}" up -d --no-deps --force-recreate "$service" || true
    fi
    exit 1
  fi
done

# Caddy only reloads its config; open connections are kept.
"${COMPOSE[@]}" up -d --no-deps judge-web
echo "Deploy finished: ${REPLICAS[*]} healthy"
