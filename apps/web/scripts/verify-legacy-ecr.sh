#!/usr/bin/env bash
# Live check of the legacy-payslip EPF reconstruction path:
#   seed a run whose payslip has NO EPF block (as pre-v3 rows did),
#   export the ECR, and assert the file discloses the reconstruction.
set -u
cd "$(dirname "$0")/.."

PORT="${PORT:-3470}"
LOG=/tmp/wz-legacy-ecr.log
GW=$(ip route | awk '/^default/ {print $3; exit}')
BASE="http://${GW}:${PORT}"
TENANT_HOST="acme.localhost:${PORT}"
COOKIES=/tmp/wz-legacy-cookies.txt
: > "$LOG"

bun scripts/make-legacy-payslip.mjs || exit 1

bunx next dev -p "$PORT" -H 0.0.0.0 >> "$LOG" 2>&1 &
ready=no
for _ in $(seq 1 60); do
  sleep 2
  if curl -s -o /dev/null --max-time 3 "$BASE/"; then ready=yes; break; fi
done
echo "server ready=$ready"
if [ "$ready" = "no" ]; then tail -15 "$LOG"; bun scripts/drop-legacy-payslip.mjs; exit 1; fi

curl -s --max-time 120 -X POST "$BASE/api/v1/auth/login" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" \
  -d '{"email":"owner@acme.com","password":"Acme@123"}' -c "$COOKIES" -o /dev/null -w "login=%{http_code}\n"

RUN_ID=$(cat db/legacy-run-id.txt)
echo "legacy run: $RUN_ID"
curl -s --max-time 120 "$BASE/api/v1/tenant/payroll/runs/$RUN_ID/export?type=ecr" \
  -H "host: $TENANT_HOST" -b "$COOKIES" -o /tmp/wz-legacy.ecr -w "export=%{http_code}\n"
echo "--- file head ---"
head -3 /tmp/wz-legacy.ecr
echo "--- checks ---"
grep -q "reconstructed from legacy payslips" /tmp/wz-legacy.ecr && echo "disclosure: present" || echo "disclosure: MISSING"
grep -q "WORKZENHR PREVIEW" /tmp/wz-legacy.ecr && echo "preview banner: present" || echo "preview banner: MISSING"

bun scripts/drop-legacy-payslip.mjs
kill %1 2>/dev/null
if command -v powershell.exe >/dev/null 2>&1; then
  powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$(wslpath -w scripts/free-ports.ps1)" >/dev/null 2>&1
fi
echo done
