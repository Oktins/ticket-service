#!/usr/bin/env bash
# Дымовая проверка TicketFlow против запущенного docker compose.
set -euo pipefail

BASE="${BASE_URL:-http://localhost:8081}"
PASSWORD="${DEMO_PASSWORD:-Demo1234!}"

if ! command -v jq >/dev/null 2>&1; then
  echo "FAIL jq не установлен"
  exit 1
fi

pass() { echo "PASS $1"; }
fail() { echo "FAIL $1"; exit 1; }

login() {
  local email="$1"
  local password="${2:-$PASSWORD}"
  curl -sS -c "$3" -H 'Content-Type: application/json' \
    -d "{\"email\":\"${email}\",\"password\":\"${password}\"}" \
    "$BASE/api/v1/auth/login"
}

echo "TicketFlow smoke $BASE"

health="$(curl -sS "$BASE/actuator/health" || true)"
echo "$health" | jq -e '.status == "UP"' >/dev/null && pass "health" || fail "health: $health"

client_body="$(login client1@ticketflow.by "$PASSWORD" /tmp/tf-smoke-client.cookie)"
client_token="$(echo "$client_body" | jq -er '.accessToken')" || fail "login client1"
pass "login client1"

category_id="$(curl -sS -H "Authorization: Bearer $client_token" "$BASE/api/v1/categories" \
  | jq -er '.[] | select(.code=="ACCESS") | .id')" || fail "category ACCESS"
ticket_body="$(curl -sS -H "Authorization: Bearer $client_token" -H 'Content-Type: application/json' \
  -d "{\"subject\":\"Дымовая проверка доступа\",\"description\":\"Не открывается общая папка после смены пароля, прошу проверить права.\",\"categoryId\":${category_id}}" \
  "$BASE/api/v1/tickets")"
ticket_id="$(echo "$ticket_body" | jq -er '.ticket.id')" || fail "create ticket: $ticket_body"
pass "create ticket $ticket_id"

agent_body="$(login agent1@ticketflow.by "$PASSWORD" /tmp/tf-smoke-agent.cookie)"
agent_token="$(echo "$agent_body" | jq -er '.accessToken')" || fail "login agent1"
pass "login agent1"

take="$(curl -sS -o /tmp/tf-smoke-take.json -w '%{http_code}' -H "Authorization: Bearer $agent_token" \
  -X POST "$BASE/api/v1/tickets/${ticket_id}/take")"
[[ "$take" == "200" ]] && pass "take" || fail "take HTTP $take"

start="$(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $agent_token" -H 'Content-Type: application/json' \
  -d '{"action":"START"}' "$BASE/api/v1/tickets/${ticket_id}/transitions")"
[[ "$start" == "200" ]] && pass "start" || fail "start HTTP $start"

wait_code="$(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $agent_token" -H 'Content-Type: application/json' \
  -d '{"action":"WAIT_CUSTOMER","comment":"Уточните, пожалуйста, путь к папке."}' \
  "$BASE/api/v1/tickets/${ticket_id}/transitions")"
[[ "$wait_code" == "200" ]] && pass "wait customer" || fail "wait customer HTTP $wait_code"

reply="$(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $client_token" -H 'Content-Type: application/json' \
  -d '{"body":"Папка files/projects/alpha, доступ нужен на чтение.","visibility":"PUBLIC"}' \
  "$BASE/api/v1/tickets/${ticket_id}/comments")"
[[ "$reply" == "201" ]] && pass "client reply" || fail "client reply HTTP $reply"

status_now="$(curl -sS -H "Authorization: Bearer $client_token" "$BASE/api/v1/tickets/${ticket_id}" | jq -er '.ticket.status')"
[[ "$status_now" == "IN_PROGRESS" ]] && pass "auto resume" || fail "auto resume status $status_now"

resolve="$(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $agent_token" -H 'Content-Type: application/json' \
  -d '{"action":"RESOLVE","comment":"Права на чтение выданы, папка должна открыться после повторного входа."}' \
  "$BASE/api/v1/tickets/${ticket_id}/transitions")"
[[ "$resolve" == "200" ]] && pass "resolve" || fail "resolve HTTP $resolve"

close="$(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $client_token" -H 'Content-Type: application/json' \
  -d '{"action":"CLOSE"}' "$BASE/api/v1/tickets/${ticket_id}/transitions")"
[[ "$close" == "200" ]] && pass "close" || fail "close HTTP $close"

client2_body="$(login client2@ticketflow.by "$PASSWORD" /tmp/tf-smoke-client2.cookie)"
client2_token="$(echo "$client2_body" | jq -er '.accessToken')" || fail "login client2"
foreign="$(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $client2_token" \
  "$BASE/api/v1/tickets/${ticket_id}")"
[[ "$foreign" == "404" ]] && pass "foreign ticket 404" || fail "foreign ticket HTTP $foreign"

illegal="$(curl -sS -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $client_token" -H 'Content-Type: application/json' \
  -d '{"action":"START"}' "$BASE/api/v1/tickets/${ticket_id}/transitions")"
[[ "$illegal" == "409" ]] && pass "illegal transition 409" || fail "illegal transition HTTP $illegal"

bad="$(curl -sS -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' \
  -d '{"email":"client1@ticketflow.by","password":"wrong-pass"}' "$BASE/api/v1/auth/login")"
[[ "$bad" == "401" ]] && pass "bad password 401" || fail "bad password HTTP $bad"

echo "SMOKE OK"
