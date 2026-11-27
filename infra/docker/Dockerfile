# syntax=docker/dockerfile:1
# ==============================================================================
# WorkZenHR - Multi-stage Production Dockerfile for Next.js Standalone
# Supports Node.js 20+ and Bun runtime
#
# BUILD SPEED DESIGN:
#   - deps layer keyed ONLY on package.json + lockfile (source edits don't reinstall)
#   - prisma generate runs BEFORE the full source copy → cached unless the
#     schema or dependencies change
#   - BuildKit cache mounts persist the Next.js build cache and bun's install
#     cache ACROSS builds → incremental rebuilds instead of cold compiles
# ==============================================================================

# ------------------------------------------------------------------------------
# 1. Base Image - Alpine with necessary C/C++ libraries and Bun
# ------------------------------------------------------------------------------
FROM node:22.14.0-alpine AS base

# Install libc6-compat and openssl for Prisma's query engine on Alpine.
RUN apk add --no-cache libc6-compat openssl

# Install Bun binary directly from official image (fast, zero npm overhead)
COPY --from=oven/bun:1.4.4-alpine /usr/local/bin/bun /usr/local/bin/bun
RUN ln -s /usr/local/bin/bun /usr/local/bin/bunx

WORKDIR /app

# ------------------------------------------------------------------------------
# 2. Dependencies - Install node_modules using Bun (lockfile-keyed cache)
# ------------------------------------------------------------------------------
FROM base AS deps
WORKDIR /app

# Copy dependency manifests + ONLY the Prisma schema (not seed files — seed
# edits must not invalidate the dependency-install layer).
COPY apps/web/package.json apps/web/bun.lock* ./
# Production uses schema.postgres.prisma: it carries the @@map/@map directives
# that match the deployed lowercase snake_case tables. The SQLite schema is
# intentionally unmapped for local dev and MUST NOT be used for prod generation.
COPY apps/web/prisma/schema.postgres.prisma ./prisma/schema.prisma

# Install dependencies; bun's download cache persists across builds.
RUN --mount=type=cache,target=/root/.bun/install/cache \
    bun install --frozen-lockfile

# ------------------------------------------------------------------------------
# 3. Builder - Generate Prisma client and compile Next.js standalone application
# ------------------------------------------------------------------------------
FROM base AS builder
WORKDIR /app

# --- Schema + deps first: prisma generate stays cached across source edits ---
COPY apps/web/package.json apps/web/bun.lock* ./
COPY apps/web/prisma ./prisma/
RUN cp ./prisma/schema.postgres.prisma ./prisma/schema.prisma
COPY --from=deps /app/node_modules ./node_modules

# Environment flags for production build
ENV NODE_ENV=production
ENV NEXT_TELEMETRY_DISABLED=1
ENV DATABASE_URL="postgresql://placeholder:placeholder@localhost:5432/placeholder"

# NEXT_PUBLIC_* values are baked into the client bundle at BUILD time. They must
# come from build args (never from a copied .env — those are dockerignored).
# Local Docker defaults to the localhost subdomain model; production overrides
# with --build-arg NEXT_PUBLIC_APP_ROOT_DOMAIN=workzenhr.in.
ARG NEXT_PUBLIC_APP_ROOT_DOMAIN=localhost:3000
ARG NEXT_PUBLIC_APP_URL=http://localhost:3000
ARG NEXT_PUBLIC_OTP_DEMO_MODE=false
ENV NEXT_PUBLIC_APP_ROOT_DOMAIN=${NEXT_PUBLIC_APP_ROOT_DOMAIN}
ENV NEXT_PUBLIC_APP_URL=${NEXT_PUBLIC_APP_URL}
ENV NEXT_PUBLIC_OTP_DEMO_MODE=${NEXT_PUBLIC_OTP_DEMO_MODE}

# Generate Prisma Client with PostgreSQL query engine (cached unless schema/deps change).
# Prisma's query-engine binary download is cached across builds via the mount.
RUN --mount=type=cache,target=/root/.cache/prisma \
    bunx prisma generate

# --- Application source last: only these layers rerun on code edits ---
COPY apps/web .
# Restore the production (mapped) schema after the source copy for build + runtime.
RUN cp ./prisma/schema.postgres.prisma ./prisma/schema.prisma

# Build Next.js with a PERSISTENT build cache (webpack/turbopack incremental
# cache survives across builds — the single biggest rebuild speedup).
RUN --mount=type=cache,target=/app/.next/cache \
    bunx next build

# Ensure static files and public directory are copied into standalone directory,
# and prune the Prisma WASM engines. @prisma/client/runtime ships one
# base64-encoded engine per database vendor (sqlite, mysql, sqlserver,
# cockroachdb, postgresql) as both .js and .mjs - ~29 MB this server never
# loads, because a Node runtime uses .prisma/client/libquery_engine-*.so.node.
# Pruning here (not in the runner) is what actually shrinks the image: a
# delete in a later layer only adds a whiteout.
RUN mkdir -p .next/standalone/.next && \
    cp -r .next/static .next/standalone/.next/ && \
    cp -r public .next/standalone/ && \
    rm -f .next/standalone/node_modules/@prisma/client/runtime/query_engine_bg.*

# Background worker bundle: a second process from the SAME source. Everything
# the worker needs is inlined except @prisma/client (engine binary + generated
# code, which lives in the standalone output). Keeping bullmq/ioredis external
# looked smaller but shipped them without their transitive deps (tslib,
# cron-parser, msgpackr, uuid), so `node worker.mjs` died with MODULE_NOT_FOUND.
RUN bun build src/worker.ts --target=node --outfile=dist/worker.mjs \
    --external @prisma/client

# ------------------------------------------------------------------------------
# 4. Runner - Minimal secure production runtime image
# ------------------------------------------------------------------------------
FROM node:22.14.0-alpine AS runner
WORKDIR /app

LABEL org.opencontainers.image.title="WorkZenHR" \
      org.opencontainers.image.description="Multi-tenant HRMS: Next.js standalone server plus payroll worker" \
      org.opencontainers.image.source="https://workzenhr.in" \
      org.opencontainers.image.licenses="Proprietary"

# Install libc6-compat and openssl for Prisma query engine on Alpine, plus curl for health checks
RUN apk add --no-cache libc6-compat openssl curl

ENV NODE_ENV=production
ENV NEXT_TELEMETRY_DISABLED=1
ENV PORT=3000
ENV HOSTNAME="0.0.0.0"

# Create unprivileged system user & group
RUN addgroup --system --gid 1001 nodejs && \
    adduser --system --uid 1001 nextjs

# Copy entrypoint script (mode set at copy time: no extra layer)
COPY --chmod=755 infra/docker/entrypoint.sh /app/entrypoint.sh

# Copy standalone build output and static assets
COPY --from=builder --chown=nextjs:nodejs /app/.next/standalone ./
COPY --from=builder --chown=nextjs:nodejs /app/.next/standalone/.next/static ./.next/static
COPY --from=builder --chown=nextjs:nodejs /app/.next/standalone/public ./public
COPY --from=builder --chown=nextjs:nodejs /app/prisma ./prisma
# Worker process (payroll + future background jobs), started by the worker
# compose service with ENABLE_WORKZEN_WORKERS=true.
COPY --from=builder --chown=nextjs:nodejs /app/dist/worker.mjs ./worker.mjs
# Generated Prisma client and runtime dependencies are included in standalone output.

# Writable paths for the unprivileged user: the local document fallback and
# Next's own cache (image optimization + ISR write to .next/cache; without
# this the first optimized image request fails with EACCES).
RUN mkdir -p /app/db/storage /app/apps/web/db/storage /app/.next/cache && \
    chown -R nextjs:nodejs /app/db /app/apps/web/db /app/.next/cache

# Drop root privileges
USER nextjs

EXPOSE 3000

# Container healthcheck - public liveness endpoint (no auth required).
# Uses Node's own fetch so the probe does not depend on curl surviving in the
# base image; 127.0.0.1 is explicit because localhost can resolve to ::1 while
# the server listens on 0.0.0.0 (IPv4 only). Verified: exit 0 on 200, 1 on 503.
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:'+(process.env.PORT||3000)+'/api/v1/platform/health').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"

# Launch through entrypoint
ENTRYPOINT ["/app/entrypoint.sh"]
