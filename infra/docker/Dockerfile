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

# Install libc6-compat and openssl for Prisma query engine on Alpine Linux
RUN apk add --no-cache libc6-compat openssl curl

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

# Ensure static files and public directory are copied into standalone directory
RUN mkdir -p .next/standalone/.next && \
    cp -r .next/static .next/standalone/.next/ && \
    cp -r public .next/standalone/

# Background worker bundle: a second process from the SAME source, run against
# the same node_modules as the web container. Prisma/bullmq/ioredis stay
# external so they resolve from the runtime image instead of being bundled twice.
RUN bun build src/worker.ts --target=node --outfile=dist/worker.mjs \
    --external @prisma/client --external bullmq --external ioredis --external pg



# ------------------------------------------------------------------------------
# 4. Runner - Minimal secure production runtime image
# ------------------------------------------------------------------------------
FROM node:22.14.0-alpine AS runner
WORKDIR /app

# Install libc6-compat and openssl for Prisma query engine on Alpine, plus curl for health checks
RUN apk add --no-cache libc6-compat openssl curl

ENV NODE_ENV=production
ENV NEXT_TELEMETRY_DISABLED=1
ENV PORT=3000
ENV HOSTNAME="0.0.0.0"

# Create unprivileged system user & group
RUN addgroup --system --gid 1001 nodejs && \
    adduser --system --uid 1001 nextjs

# Copy entrypoint script
COPY infra/docker/entrypoint.sh /app/entrypoint.sh
RUN chmod +x /app/entrypoint.sh

# Copy standalone build output and static assets
COPY --from=builder --chown=nextjs:nodejs /app/.next/standalone ./
COPY --from=builder --chown=nextjs:nodejs /app/.next/standalone/.next/static ./.next/static
COPY --from=builder --chown=nextjs:nodejs /app/.next/standalone/public ./public
COPY --from=builder --chown=nextjs:nodejs /app/prisma ./prisma
# Worker process (payroll + future background jobs), started by the worker
# compose service with ENABLE_WORKZEN_WORKERS=true.
COPY --from=builder --chown=nextjs:nodejs /app/dist/worker.mjs ./worker.mjs
# Generated Prisma client and runtime dependencies are included in standalone output.

# Writable storage for explicit local-development document fallback
RUN mkdir -p /app/db/storage /app/apps/web/db/storage && chown -R nextjs:nodejs /app/db /app/apps/web/db

# Drop root privileges
# Queue client libraries used by the worker entrypoint (pure JS).
COPY --from=builder --chown=nextjs:nodejs /app/node_modules/bullmq ./node_modules/bullmq
COPY --from=builder --chown=nextjs:nodejs /app/node_modules/ioredis ./node_modules/ioredis

USER nextjs

EXPOSE 3000

# Container healthcheck — public liveness endpoint (no auth required)
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD curl -f http://localhost:3000/api/v1/platform/health || exit 1

# Launch through entrypoint
ENTRYPOINT ["/app/entrypoint.sh"]
