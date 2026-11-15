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

# Автоматическая маршрутизация: ждём до 30 с, пока алгоритм 1 назначит исполнителя.
assignee_id=""
for _ in $(seq 1 30); do
  routed="$(curl -sS -H "Authorization: Bearer $client_token" "$BASE/api/v1/tickets/${ticket_id}")"
  if [[ "$(echo "$routed" | jq -r '.ticket.status')" == "ASSIGNED" ]]; then
    assignee_id="$(echo "$routed" | jq -r '.ticket.assigneeId')"
    break
  fi
  sleep 1
done
[[ -n "$assignee_id" && "$assignee_id" != "null" ]] \
  && pass "routed to user $assignee_id ($(echo "$routed" | jq -r '.ticket.categoryName'), $(echo "$routed" | jq -r '.ticket.groupName'))" \
  || fail "routed: ticket is still $(echo "$routed" | jq -r '.ticket.status') after 30 s"

# E-mail исполнителя берём из списка пользователей под администратором.
admin_body="$(login admin@ticketflow.by "$PASSWORD" /tmp/tf-smoke-admin.cookie)"
admin_token="$(echo "$admin_body" | jq -er '.accessToken')" || fail "login admin"
agent_email="$(curl -sS -H "Authorization: Bearer $admin_token" "$BASE/api/v1/admin/users?size=100" \
  | jq -er --argjson id "$assignee_id" '.content[] | select(.id == $id) | .email')" || fail "assignee e-mail"

agent_body="$(login "$agent_email" "$PASSWORD" /tmp/tf-smoke-agent.cookie)"
agent_token="$(echo "$agent_body" | jq -er '.accessToken')" || fail "login $agent_email"
pass "login $agent_email"

# Уведомление исполнителю создаётся потребителем ticket.events, поэтому тоже с ожиданием.
notified=""
for _ in $(seq 1 30); do
  notified="$(curl -sS -H "Authorization: Bearer $agent_token" "$BASE/api/v1/notifications?size=50" \
    | jq -r --argjson id "$ticket_id" '[.content[] | select(.ticketId == $id and .type == "TICKET_ASSIGNED")] | length')"
  [[ "$notified" =~ ^[1-9] ]] && break
  sleep 1
done
[[ "$notified" =~ ^[1-9] ]] && pass "notification for assignee" || fail "notification for assignee"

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
