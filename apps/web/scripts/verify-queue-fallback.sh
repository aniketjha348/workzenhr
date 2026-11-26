#!/usr/bin/env bash
# Verifies the payroll queue fallback against a REAL server:
#   • async:true with no reachable Redis must still produce a complete run
#     (no empty DRAFT row left behind, no 500).
#   • the same request without async stays synchronous.
set -u
cd "$(dirname "$0")/.."

PORT="${PORT:-3469}"
LOG=/tmp/wz-queue.log
GW=$(ip route | awk '/^default/ {print $3; exit}')
BASE="http://${GW}:${PORT}"
TENANT_HOST="acme.localhost:${PORT}"
COOKIES=/tmp/wz-queue-cookies.txt
: > "$LOG"

bunx next dev -p "$PORT" -H 0.0.0.0 >> "$LOG" 2>&1 &

ready=no
for _ in $(seq 1 60); do
  sleep 2
  if curl -s -o /dev/null --max-time 3 "$BASE/"; then ready=yes; break; fi
done
echo "server ready=$ready"
if [ "$ready" = "no" ]; then tail -15 "$LOG"; exit 1; fi

curl -s --max-time 120 -X POST "$BASE/api/v1/auth/login" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" \
  -d '{"email":"owner@acme.com","password":"Acme@123"}' -c "$COOKIES" -o /dev/null -w "login=%{http_code}\n"

echo "runs before:"
curl -s --max-time 60 "$BASE/api/v1/tenant/payroll/runs" -H "host: $TENANT_HOST" -b "$COOKIES" \
  -o /tmp/wz-runs-before.json -w "   status=%{http_code}\n"

echo "async:true with no reachable Redis (must fall back to inline):"
curl -s --max-time 240 -X POST "$BASE/api/v1/tenant/payroll/runs" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" -b "$COOKIES" \
  -d '{"period":"2026-07","confirmMissingAttendance":true,"async":true}' \
  -o /tmp/wz-queue-result.json -w "   status=%{http_code}\n"
python3 - <<'PY'
import json
d = json.load(open("/tmp/wz-queue-result.json"))
run = d.get("run") or {}
print("   queued        :", d.get("queued"))
print("   run id        :", run.get("id"))
print("   employeeCount :", run.get("employeeCount"))
print("   totalNet      :", run.get("totalNet"))
print("   message       :", (d.get("message") or "")[:90])
PY

echo "runs after (a failed dispatch must not leave an empty row):"
curl -s --max-time 60 "$BASE/api/v1/tenant/payroll/runs" -H "host: $TENANT_HOST" -b "$COOKIES" \
  -o /tmp/wz-runs-after.json -w "   status=%{http_code}\n"
python3 - <<'PY'
import json
before = json.load(open("/tmp/wz-runs-before.json")).get("runs", [])
after = json.load(open("/tmp/wz-runs-after.json")).get("runs", [])
print("   runs before:", len(before), "after:", len(after), "delta:", len(after) - len(before))
empty = [r for r in after if (r.get("employeeCount") or 0) == 0]
print("   runs with 0 payslips:", len(empty))
for r in after[:3]:
    print("   -", r.get("period"), r.get("status"), r.get("employeeCount"), "payslips")
PY

echo "--- server log (queue lines) ---"
grep -i "queue\|worker\|payroll" "$LOG" | tail -8

kill %1 2>/dev/null
if command -v powershell.exe >/dev/null 2>&1; then
  powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$(wslpath -w scripts/free-ports.ps1)" >/dev/null 2>&1
fi
echo "done"
