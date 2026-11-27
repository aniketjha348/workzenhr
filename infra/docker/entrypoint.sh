#!/bin/sh
set -e

echo "==> [WorkZenHR] Starting container initialization..."

# Schema changes are applied by the deployment job with:
#   prisma migrate deploy --schema prisma/schema.postgres.prisma
# The runtime container never mutates schema or seeds data.

# A task definition that overrides CMD (the ECS worker sets
# command = ["node", "/app/worker.mjs"]) still runs this ENTRYPOINT, so
# arguments are the process to start. Ignoring them started a second web
# server inside the worker container, which died on EADDRINUSE.
if [ "$#" -gt 0 ]; then
  echo "==> [WorkZenHR] Running container command: $*"
  exec "$@"
fi

echo "==> [WorkZenHR] Launching Next.js standalone server on port ${PORT:-3000}..."
exec node server.js
