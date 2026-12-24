#!/usr/bin/env bash

set -euo pipefail

COMPOSE_FILE="docker-compose.prod.yml"
PROJECT_DIR="${PROJECT_DIR:-/home/manu/api-casino}"

APP_PORT="${PORT:-8083}"

# The name in docker-compose.prod.yml, and the last one that was healthy, to go back to.
IMAGE="api-casino-app"
PREVIOUS_IMAGE="$IMAGE:previous"

HEALTH_URL="http://localhost:${APP_PORT}/actuator/health"

start() {
    docker compose -f "$COMPOSE_FILE" up -d --no-build --remove-orphans
}

wait_until_healthy() {
    echo ":: waiting for app to report healthy (60s limit)..."

    for i in {1..20}; do
        if curl -sf "$HEALTH_URL" > /dev/null; then
            echo ":: healthy after ${i} probes"
            return 0
        fi
        sleep 3
    done

    return 1
}

cd "$PROJECT_DIR"
echo ":: deploy starting on $(hostname) at $(date -Is)"
echo ":: head = $(git rev-parse --short HEAD) ($(git log -1 --pretty=%s))"

# Only for the first deploy that can go back: after it, each healthy one is tagged below.
if ! docker image inspect "$PREVIOUS_IMAGE" > /dev/null 2>&1 && docker image inspect "$IMAGE" > /dev/null 2>&1; then
    docker tag "$IMAGE" "$PREVIOUS_IMAGE"
fi

docker compose -f "$COMPOSE_FILE" build --pull

if start && wait_until_healthy; then
    docker tag "$IMAGE" "$PREVIOUS_IMAGE"
    docker image prune -f > /dev/null || true
    docker builder prune -f --filter until=168h > /dev/null || true
    echo ":: deploy succeeded"
    exit 0
fi

echo ":: app failed to start or to report healthy — dumping last 80 log lines"
docker compose -f "$COMPOSE_FILE" logs --tail=80 app || true

if docker image inspect "$PREVIOUS_IMAGE" > /dev/null 2>&1; then
    echo ":: going back to the previous image"
    docker tag "$PREVIOUS_IMAGE" "$IMAGE"

    if start && wait_until_healthy; then
        echo ":: the previous version is running again"
    else
        echo ":: the previous version failed too"
    fi
fi

echo ":: deploy failed"
exit 1
