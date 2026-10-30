#!/usr/bin/env bash
# Сохраняет OpenAPI ticket-service в docs/api/openapi.json.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BASE="${1:-http://localhost:8081}"
mkdir -p "$ROOT/docs/api"
curl -fsS "$BASE/v3/api-docs" -o "$ROOT/docs/api/openapi.json"
echo "Спецификация сохранена: $ROOT/docs/api/openapi.json"
