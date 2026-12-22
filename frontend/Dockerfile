# WorkZenHR frontend (Next.js standalone output — next.config.ts: output "standalone")
# Deps/build use Bun with the committed lockfile (same as CI:
# `bun install --frozen-lockfile`), so the shipped image matches the
# tested tree. Runtime is Node 22 (matches .nvmrc; Node 20 is EOL).
#
# deps/builder run on $BUILDPLATFORM and the runner stage on the target
# platform. The standalone server is plain JavaScript (no next/image, so no
# sharp at runtime), which lets an ARM64 image build natively on x86 CI
# instead of emulating Bun and the Next.js compiler under QEMU.
FROM --platform=$BUILDPLATFORM oven/bun:1 AS deps
WORKDIR /app
COPY package.json bun.lock ./
RUN bun install --frozen-lockfile

FROM --platform=$BUILDPLATFORM oven/bun:1 AS builder
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .
# Rewrites are baked at build time — BACKEND_URL must exist before build
# so the standalone manifest proxies /api/* to the backend service.
ARG BACKEND_URL=http://backend:8080
ENV BACKEND_URL=$BACKEND_URL
# Host topology + canonical SEO origin are inlined at build time; must match
# the backend tenant suffix. Required: the production build fails without a
# valid public domain (e.g. --build-arg NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in).
ARG NEXT_PUBLIC_BASE_DOMAIN
ENV NEXT_PUBLIC_BASE_DOMAIN=$NEXT_PUBLIC_BASE_DOMAIN
# Canonical public origin for SEO/metadata. Optional: falls back to the base
# domain when unset, but production deploys should pass it explicitly.
ARG NEXT_PUBLIC_SITE_ORIGIN=
ENV NEXT_PUBLIC_SITE_ORIGIN=$NEXT_PUBLIC_SITE_ORIGIN
RUN bun run build

FROM node:22-alpine AS runner
WORKDIR /app
ENV NODE_ENV=production
COPY --from=builder /app/.next/standalone ./
COPY --from=builder /app/.next/static ./.next/static
COPY --from=builder /app/public ./public
# Runtime ships only the standalone server: drop npm/corepack (bundled with
# the node alpine image, unused at runtime, and the source of most Trivy
# HIGH/CRITICAL findings in its transitive deps) and apply Alpine upgrades.
RUN apk upgrade --no-cache \
    && rm -rf /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/corepack \
       /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack
# Non-root runtime (the official node image ships an unprivileged `node` user);
# Next.js needs write access to its cache directory at runtime.
RUN chown -R node:node /app
USER node
EXPOSE 3000
CMD ["node", "server.js"]
