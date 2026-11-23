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
FROM node:20-alpine AS base

# Install libc6-compat and openssl for Prisma query engine on Alpine Linux
RUN apk add --no-cache libc6-compat openssl curl

# Install Bun binary directly from official image (fast, zero npm overhead)
COPY --from=oven/bun:1-alpine /usr/local/bin/bun /usr/local/bin/bun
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
COPY apps/web/prisma/schema.prisma ./prisma/schema.prisma

# Configure PostgreSQL for Docker production build.
# schema.prisma is the single schema the code is type-checked against; only the
# provider is swapped for Docker (schema.postgres.prisma is a reference copy).
RUN sed -i 's/provider = "sqlite"/provider = "postgresql"/' ./prisma/schema.prisma

# Install dependencies; bun's download cache persists across builds.
RUN --mount=type=cache,target=/root/.bun/install/cache \
    bun install --frozen-lockfile || bun install

# ------------------------------------------------------------------------------
# 3. Builder - Generate Prisma client and compile Next.js standalone application
# ------------------------------------------------------------------------------
FROM base AS builder
WORKDIR /app

# --- Schema + deps first: prisma generate stays cached across source edits ---
COPY apps/web/package.json apps/web/bun.lock* ./
COPY apps/web/prisma ./prisma/
RUN sed -i 's/provider = "sqlite"/provider = "postgresql"/' ./prisma/schema.prisma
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
ARG NEXT_PUBLIC_OTP_DEMO_MODE=true
ENV NEXT_PUBLIC_APP_ROOT_DOMAIN=${NEXT_PUBLIC_APP_ROOT_DOMAIN}
ENV NEXT_PUBLIC_APP_URL=${NEXT_PUBLIC_APP_URL}
ENV NEXT_PUBLIC_OTP_DEMO_MODE=${NEXT_PUBLIC_OTP_DEMO_MODE}

# Generate Prisma Client with PostgreSQL query engine (cached unless schema/deps change).
# Prisma's query-engine binary download is cached across builds via the mount.
RUN --mount=type=cache,target=/root/.cache/prisma \
    bunx prisma generate

# --- Application source last: only these layers rerun on code edits ---
COPY apps/web .
# The source copy restores the sqlite provider; re-swap for runtime db push.
RUN sed -i 's/provider = "sqlite"/provider = "postgresql"/' ./prisma/schema.prisma

# Build Next.js with a PERSISTENT build cache (webpack/turbopack incremental
# cache survives across builds — the single biggest rebuild speedup).
RUN --mount=type=cache,target=/app/.next/cache \
    bunx next build

# Ensure static files and public directory are copied into standalone directory
RUN mkdir -p .next/standalone/.next && \
    cp -r .next/static .next/standalone/.next/ && \
    cp -r public .next/standalone/

# ------------------------------------------------------------------------------
# 3b. Prisma CLI tree — the runner needs the FULL prisma CLI dependency graph
#     (db push at boot), not just the generated client.
# ------------------------------------------------------------------------------
FROM base AS prisma-cli
WORKDIR /cli
# Same semver range as apps/web/package.json so the CLI tree resolves to the
# SAME prisma version the builder generates the client with (avoids mixing
# 6.11 CLI deps with 6.19 @prisma/config, which needs `effect`).
RUN --mount=type=cache,target=/root/.bun/install/cache \
    echo '{"name":"prisma-cli","private":true}' > package.json && bun add 'prisma@^6.11.1'

# ------------------------------------------------------------------------------
# 4. Runner - Minimal secure production runtime image
# ------------------------------------------------------------------------------
FROM node:20-alpine AS runner
WORKDIR /app

# Install libc6-compat and openssl for Prisma query engine on Alpine, plus curl for health checks
RUN apk add --no-cache libc6-compat openssl curl

# Copy Bun binary to allow automatic schema migrations
COPY --from=base /usr/local/bin/bun /usr/local/bin/bun
RUN ln -s /usr/local/bin/bun /usr/local/bin/bunx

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
# Source for the boot-time seed/sync scripts (they import src/lib via relative paths)
COPY --from=builder --chown=nextjs:nodejs /app/src ./src
# Full Prisma CLI dependency tree (db push), then the generated client
COPY --from=prisma-cli --chown=nextjs:nodejs /cli/node_modules ./node_modules
COPY --from=builder --chown=nextjs:nodejs /app/node_modules/prisma ./node_modules/prisma
COPY --from=builder --chown=nextjs:nodejs /app/node_modules/@prisma ./node_modules/@prisma
COPY --from=builder --chown=nextjs:nodejs /app/node_modules/.prisma ./node_modules/.prisma

# Writable storage for document uploads / seed artifacts (unprivileged user)
RUN mkdir -p /app/db/storage && chown -R nextjs:nodejs /app/db

# Drop root privileges
USER nextjs

EXPOSE 3000

# Container healthcheck — public liveness endpoint (no auth required)
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD curl -f http://localhost:3000/api/v1/platform/health || exit 1

# Launch through entrypoint
ENTRYPOINT ["/app/entrypoint.sh"]
