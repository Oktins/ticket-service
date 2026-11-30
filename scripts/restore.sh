#!/usr/bin/env bash
# Восстановление в пустую базу данных. Сбои откатывают все восстановленные записи.
set -euo pipefail

if [[ $# -lt 1 || $# -gt 2 ]]; then
  echo "Использование: scripts/restore.sh backups/ticketflow-*.sql [имя_пустой_базы]" >&2
  exit 1
fi

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FILE="$1"
if [[ ! -f "$FILE" ]]; then
  echo "Файл не найден: $FILE" >&2
  exit 1
fi
cd "$ROOT"

docker compose exec -T postgres sh -c '
  exec psql --username="$POSTGRES_USER" --dbname="${1:-$POSTGRES_DB}" --single-transaction -v ON_ERROR_STOP=1
' sh "${2:-}" < "$FILE"
echo "База восстановлена из $FILE"
