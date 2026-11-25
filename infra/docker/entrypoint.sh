#!/bin/sh
set -e

echo "==> [WorkZenHR] Starting container initialization..."

# Schema changes are applied by the deployment job with:
#   prisma migrate deploy --schema prisma/schema.postgres.prisma
# The runtime container never mutates schema or seeds data.

echo "==> [WorkZenHR] Launching Next.js standalone server on port ${PORT:-3000}..."
exec node apps/web/server.js
