#!/usr/bin/env bash
# Boot a dev server and exercise real HTTP endpoints.
#
# Notes for this sandbox:
#  • The dev server runs as a WINDOWS process while this shell is WSL, so it must
#    bind 0.0.0.0 and be reached through the WSL default gateway, not 127.0.0.1.
#  • Output is written to a file (a closed parent pipe kills the server via EPIPE).
set -u
cd "$(dirname "$0")/.."

PORT="${PORT:-3467}"
LOG=/tmp/wz-smoke.log
GW=$(ip route | awk '/^default/ {print $3; exit}')
BASE="http://${GW}:${PORT}"
TENANT_HOST="acme.localhost:${PORT}"
: > "$LOG"

bunx next dev -p "$PORT" -H 0.0.0.0 >> "$LOG" 2>&1 &
PID=$!

ready=no
for _ in $(seq 1 60); do
  sleep 2
  if curl -s -o /dev/null --max-time 3 "$BASE/"; then ready=yes; break; fi
done
echo "server ready=$ready pid=$PID base=$BASE"
if [ "$ready" = "no" ]; then echo "--- log ---"; tail -15 "$LOG"; kill "$PID" 2>/dev/null; exit 1; fi

echo
echo "1) GET / (marketing page)"
curl -s -o /dev/null -w "   status=%{http_code} bytes=%{size_download}\n" --max-time 90 "$BASE/"

echo "2) POST /api/v1/auth/login — tenant host, valid credentials"
curl -s --max-time 180 -X POST "$BASE/api/v1/auth/login" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" \
  -d '{"email":"owner@acme.com","password":"Acme@123"}' \
  -c /tmp/wz-cookies.txt -w "\n   status=%{http_code}\n" | head -c 600

echo "3) GET /api/v1/auth/session — with cookie from step 2"
curl -s --max-time 90 "$BASE/api/v1/auth/session" \
  -H "host: $TENANT_HOST" -b /tmp/wz-cookies.txt -w "\n   status=%{http_code}\n" | head -c 400

echo "4) GET /api/v1/tenant/employees — authorised"
curl -s -o /dev/null --max-time 90 "$BASE/api/v1/tenant/employees" \
  -H "host: $TENANT_HOST" -b /tmp/wz-cookies.txt -w "   status=%{http_code}\n"

echo "5) GET /api/v1/tenant/employees — no cookie (expect 401)"
curl -s -o /dev/null --max-time 90 "$BASE/api/v1/tenant/employees" \
  -H "host: $TENANT_HOST" -w "   status=%{http_code}\n"

echo "6) POST login from foreign Origin (expect 403 CSRF)"
curl -s -o /dev/null --max-time 90 -X POST "$BASE/api/v1/auth/login" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" \
  -H "origin: https://evil.example" -d '{"email":"a@b.c","password":"x"}' -w "   status=%{http_code}\n"

echo "7) POST login on apex without workspace (expect WORKSPACE_REQUIRED)"
curl -s --max-time 90 -X POST "$BASE/api/v1/auth/login" \
  -H "content-type: application/json" -H "host: localhost:$PORT" \
  -d '{"email":"owner@acme.com","password":"wrong"}' -w "\n   status=%{http_code}\n" | head -c 300

echo "8) POST check-in (attendance path, real body)"
curl -s --max-time 90 -X POST "$BASE/api/v1/tenant/attendance/check-in" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" \
  -b /tmp/wz-cookies.txt -d '{"action":"check-in","method":"WEB","latitude":12.97,"longitude":77.59}' -w "\n   status=%{http_code}\n" | head -c 300

echo "9) GET payroll export for an unknown run (expect a JSON error, not a crash)"
curl -s --max-time 90 "$BASE/api/v1/tenant/payroll/runs/missing/export?type=esi" \
  -H "host: $TENANT_HOST" -b /tmp/wz-cookies.txt -w "\n   status=%{http_code}\n" | head -c 300

echo "10) PATCH settings with payslipAllowances (tenant-configurable allowances)"
curl -s --max-time 90 -X PATCH "$BASE/api/v1/tenant/settings" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" \
  -b /tmp/wz-cookies.txt -d '{"payslipAllowances":{"conveyance":2000,"medical":1500}}' -w "\n   status=%{http_code}\n" | head -c 300

echo "11) GET settings — allowances persisted"
curl -s --max-time 90 "$BASE/api/v1/tenant/settings" \
  -H "host: $TENANT_HOST" -b /tmp/wz-cookies.txt -o /tmp/wz-settings.json -w "   status=%{http_code}\n"
python3 -c "import json;d=json.load(open('/tmp/wz-settings.json'));print('   payslipAllowances =',d.get('settings',{}).get('payslipAllowances'))" 2>/dev/null

echo "12) PATCH settings with an invalid allowance (expect 422, never a silent 0)"
curl -s -o /dev/null --max-time 90 -X PATCH "$BASE/api/v1/tenant/settings" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" \
  -b /tmp/wz-cookies.txt -d '{"payslipAllowances":{"conveyance":-5,"medical":1500}}' -w "   status=%{http_code}\n"

echo
echo "--- server log: last 12 lines ---"
tail -12 "$LOG"

kill "$PID" 2>/dev/null
# The dev server runs as a Windows process, so a WSL-side kill does not release
# the port; stop it by port through PowerShell.
if command -v powershell.exe >/dev/null 2>&1; then
  powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$(wslpath -w scripts/free-ports.ps1)" >/dev/null 2>&1
fi
sleep 1
echo "server stopped"
