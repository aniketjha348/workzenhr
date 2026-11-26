#!/usr/bin/env bash
# Verifies the single-default-layer change end to end: create an employee without
# taxRegime/employmentStatus/employmentType and confirm the Prisma schema supplied
# them, then delete the record.
set -u
cd "$(dirname "$0")/.."

PORT="${PORT:-3471}"
LOG=/tmp/wz-defaults.log
GW=$(ip route | awk '/^default/ {print $3; exit}')
BASE="http://${GW}:${PORT}"
TENANT_HOST="acme.localhost:${PORT}"
COOKIES=/tmp/wz-defaults-cookies.txt
: > "$LOG"

bunx next dev -p "$PORT" -H 0.0.0.0 >> "$LOG" 2>&1 &
ready=no
for _ in $(seq 1 60); do
  sleep 2
  if curl -s -o /dev/null --max-time 3 "$BASE/"; then ready=yes; break; fi
done
echo "server ready=$ready"
if [ "$ready" = "no" ]; then tail -12 "$LOG"; exit 1; fi

curl -s --max-time 120 -X POST "$BASE/api/v1/auth/login" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" \
  -d '{"email":"owner@acme.com","password":"Acme@123"}' -c "$COOKIES" -o /dev/null -w "login=%{http_code}\n"

echo "create employee WITHOUT the three defaulted fields:"
curl -s --max-time 120 -X POST "$BASE/api/v1/tenant/employees" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" -b "$COOKIES" \
  -d '{"firstName":"Default","lastName":"Check","email":"default.check@acme.com","joiningDate":"2026-11-01","grossMonthly":40000,"basicPercent":50,"hraPercent":20}' \
  -o /tmp/wz-defaults.json -w "   status=%{http_code}\n"

python3 - <<'PY'
import json
try:
    d = json.load(open("/tmp/wz-defaults.json"))
except Exception as exc:
    print("   unreadable response:", exc); raise SystemExit(1)
emp = d.get("employee") or {}
print("   taxRegime        :", emp.get("taxRegime"))
print("   employmentStatus :", emp.get("employmentStatus"))
print("   employmentType   :", emp.get("employmentType"))
ok = emp.get("taxRegime") == "NEW" and emp.get("employmentStatus") == "ACTIVE" and emp.get("employmentType") == "FULL_TIME"
print("   verdict          :", "PASS (schema applied the defaults)" if ok else "FAIL")
open("/tmp/wz-defaults-ok.txt", "w").write("1" if ok else "0")
open("/tmp/wz-defaults-id.txt", "w").write(emp.get("id") or "")
PY

EMP_ID=$(tr -d '[:space:]' < /tmp/wz-defaults-id.txt)
if [ -n "${EMP_ID:-}" ]; then
  curl -s -o /dev/null --max-time 60 -X DELETE "$BASE/api/v1/tenant/employees/$EMP_ID" \
    -H "host: $TENANT_HOST" -b "$COOKIES" -w "cleanup delete=%{http_code}\n"
fi

kill %1 2>/dev/null
if command -v powershell.exe >/dev/null 2>&1; then
  powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$(wslpath -w scripts/free-ports.ps1)" >/dev/null 2>&1
fi
echo done
