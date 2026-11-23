#!/bin/sh
set -e

echo "==> [WorkZenHR] Starting container initialization..."

# 1. Sync PostgreSQL schema (only for local/Docker Postgres, NOT for Supabase/external DBs)
# Supabase/external databases: schema is managed via migrations/dashboard, not db push.
# pgbouncer (Supabase pooler) doesn't support DDL, so db push hangs there.
if [ -n "$DATABASE_URL" ] && echo "$DATABASE_URL" | grep -q "postgres"; then
  if echo "$DATABASE_URL" | grep -q "pooler.supabase\|supabase.co"; then
    echo "==> [WorkZenHR] External Supabase DB detected — skipping schema push (managed via Supabase dashboard)."
  else
    echo "==> [WorkZenHR] Syncing PostgreSQL schema with Prisma..."
    if [ -f "./node_modules/prisma/build/index.js" ]; then
      timeout 60 node ./node_modules/prisma/build/index.js db push --skip-generate --accept-data-loss || echo "==> [WorkZenHR] DB push skipped or failed, continuing..."
    else
      timeout 60 bunx prisma db push --skip-generate --accept-data-loss || echo "==> [WorkZenHR] DB push fallback skipped or failed, continuing..."
    fi
  fi

  # 2. Always sync plans/pricing from src/lib/plans.ts (idempotent upserts,
  #    never touches tenant data) so the DB can't drift from the code.
  echo "==> [WorkZenHR] Syncing plans & global settings..."
  bun prisma/sync-plans.ts || echo "==> [WorkZenHR] Plan sync failed, continuing..."

  # 3. First-boot seed ONLY when the database has no tenants.
  if [ "$SEED_ON_BOOT" = "true" ]; then
    TENANTS=$(node -e "const{PrismaClient}=require('@prisma/client');const p=new PrismaClient();p.tenant.count().then(c=>{console.log(c);return p.\$disconnect()}).catch(()=>console.log(-1))" 2>/dev/null || echo -1)
    if [ "$TENANTS" = "0" ]; then
      echo "==> [WorkZenHR] Empty database — seeding demo data (first boot)..."
      bun prisma/seed.ts || echo "==> [WorkZenHR] Seed failed, continuing with empty database..."
    else
      echo "==> [WorkZenHR] Skipping seed (tenants present: $TENANTS)."
    fi
  fi
fi

echo "==> [WorkZenHR] Launching Next.js standalone server on port ${PORT:-3000}..."
exec node server.js
