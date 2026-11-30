#!/usr/bin/env bash
# Резервная копия БД TicketFlow (pg_dump через docker compose).
set -euo pipefail
umask 077

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

DIR="${BACKUP_DIR:-$ROOT/backups}"
mkdir -p "$DIR"
STAMP="$(date +%Y%m%d-%H%M%S)"
FILE="$(mktemp "$DIR/ticketflow-${STAMP}-XXXXXX")"
trap 'rm -f "$FILE"' EXIT

docker compose exec -T postgres sh -c 'exec pg_dump --username="$POSTGRES_USER" --dbname="$POSTGRES_DB" --no-owner --no-acl' > "$FILE"
mv "$FILE" "$FILE.sql"
trap - EXIT
echo "Резервная копия записана: $FILE.sql"
