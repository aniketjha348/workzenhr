#!/usr/bin/env bash
# ==============================================================================
# WorkZenHR verification gate — mirrors REGRESSION_RESULTS.md
#
# Usage:
#   bash infra/scripts/verify.sh           # generate, typecheck, lint, tests, mobile
#   bash infra/scripts/verify.sh --build   # also run the standalone production build
#
# Requires bun on PATH and a working bash. Each step prints a banner and aborts
# on the first failure (set -e), so a non-zero exit always identifies the gate
# that failed.
# ==============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
RUN_BUILD=0
for arg in "$@"; do
  case "$arg" in
    --build) RUN_BUILD=1 ;;
    *) echo "Unknown option: $arg" >&2; exit 2 ;;
  esac
done

step() { printf '\n== %s ==\n' "$1"; }

step "Prisma client (PostgreSQL schema)"
(cd "$ROOT/apps/web" && bunx prisma generate --schema prisma/schema.postgres.prisma)

step "Web typecheck"
(cd "$ROOT/apps/web" && bun run typecheck)

step "Web lint"
(cd "$ROOT/apps/web" && bun run lint)

step "Web unit & regression tests"
(cd "$ROOT/apps/web" && bun test tests/)

step "Mobile typecheck"
(cd "$ROOT/apps/mobile" && bun run typecheck)

if [ "$RUN_BUILD" -eq 1 ]; then
  step "Standalone production build"
  (cd "$ROOT/apps/web" && bun run build)
fi

step "All requested gates passed"
