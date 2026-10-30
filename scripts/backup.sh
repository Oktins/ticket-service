#!/usr/bin/env bash
# Резервная копия БД TicketFlow (pg_dump через docker compose).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if [[ -f .env ]]; then
  set -a
  # shellcheck disable=SC1091
  source .env
  set +a
fi

DB_USER="${POSTGRES_USER:-ticketflow}"
DB_NAME="${POSTGRES_DB:-ticketflow}"
mkdir -p "$ROOT/backups"
STAMP="$(date +%Y%m%d-%H%M%S)"
FILE="$ROOT/backups/ticketflow-${STAMP}.sql"

docker compose exec -T postgres pg_dump -U "$DB_USER" -d "$DB_NAME" --no-owner --no-acl > "$FILE"
echo "Резервная копия записана: $FILE"
