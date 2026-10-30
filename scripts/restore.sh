#!/usr/bin/env bash
# Восстановление БД TicketFlow из файла, созданного scripts/backup.sh.
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Использование: scripts/restore.sh backups/ticketflow-YYYYMMDD-HHMMSS.sql" >&2
  exit 1
fi

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
FILE="$1"
if [[ ! -f "$FILE" ]]; then
  echo "Файл не найден: $FILE" >&2
  exit 1
fi

if [[ -f .env ]]; then
  set -a
  # shellcheck disable=SC1091
  source .env
  set +a
fi

DB_USER="${POSTGRES_USER:-ticketflow}"
DB_NAME="${POSTGRES_DB:-ticketflow}"

docker compose exec -T postgres psql -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1 < "$FILE"
echo "База восстановлена из $FILE"
