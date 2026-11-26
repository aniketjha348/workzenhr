#!/usr/bin/env bash
# End-to-end check of the tenant-configurable payslip allowances:
# settings -> payroll run -> stored payslip line items -> statutory export.
set -u
cd "$(dirname "$0")/.."

PORT="${PORT:-3468}"
LOG=/tmp/wz-allowances.log
GW=$(ip route | awk '/^default/ {print $3; exit}')
BASE="http://${GW}:${PORT}"
TENANT_HOST="acme.localhost:${PORT}"
COOKIES=/tmp/wz-allow-cookies.txt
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

curl -s --max-time 60 -X PATCH "$BASE/api/v1/tenant/settings" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" -b "$COOKIES" \
  -d '{"payslipAllowances":{"conveyance":3000,"medical":2000}}' -o /dev/null -w "settings=%{http_code}\n"

RUN_JSON=$(curl -s --max-time 180 -X POST "$BASE/api/v1/tenant/payroll/runs" \
  -H "content-type: application/json" -H "host: $TENANT_HOST" -b "$COOKIES" \
  -d '{"period":"2026-08","confirmMissingAttendance":true}')
echo "run response: $(echo "$RUN_JSON" | head -c 200)"

RUN_ID=$(echo "$RUN_JSON" | python3 -c "import json,sys;print(json.load(sys.stdin).get('run',{}).get('id',''))" 2>/dev/null)
echo "run id: ${RUN_ID:-<none>}"

if [ -n "${RUN_ID:-}" ]; then
  curl -s --max-time 120 "$BASE/api/v1/tenant/payroll/runs/$RUN_ID" \
    -H "host: $TENANT_HOST" -b "$COOKIES" -o /tmp/wz-run.json -w "run detail=%{http_code}\n"
  python3 - <<'PY'
import json
d = json.load(open("/tmp/wz-run.json"))
payslips = d.get("payslips") or []
print("payslips:", len(payslips))
if payslips:
    p = payslips[0]
    lines = p.get("earnings") or []
    named = {l.get("name"): l.get("amount") for l in lines if isinstance(l, dict)}
    conv = next((v for k, v in named.items() if k and "Conveyance" in k), None)
    med = next((v for k, v in named.items() if k and "Medical" in k), None)
    print("first payslip conveyance:", conv, "medical:", med)
    print("gross:", p.get("gross"), "totalEarnings:", p.get("totalEarnings"))
PY

  curl -s --max-time 120 "$BASE/api/v1/tenant/payroll/runs/$RUN_ID/export?type=esi" \
    -H "host: $TENANT_HOST" -b "$COOKIES" -o /tmp/wz-esi.csv -w "export=%{http_code}\n"
  echo "--- export head ---"
  head -3 /tmp/wz-esi.csv
fi

kill %1 2>/dev/null
if command -v powershell.exe >/dev/null 2>&1; then
  powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$(wslpath -w scripts/free-ports.ps1)" >/dev/null 2>&1
fi
echo "done"
