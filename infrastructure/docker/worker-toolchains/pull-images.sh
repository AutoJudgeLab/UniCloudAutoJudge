#!/usr/bin/env sh
# Prepares the sandbox images on a worker host (run once after provisioning and after upgrades).
# The worker starts containers with --pull never, so every enabled language image must exist locally.
set -eu
cd "$(dirname "$0")"
docker compose pull --ignore-buildable
docker compose build
docker image ls --format '{{.Repository}}:{{.Tag}}' | sort
