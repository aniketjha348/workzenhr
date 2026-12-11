# WorkZenHR frontend (Next.js standalone output — next.config.ts: output "standalone")
# Deps/build use Bun with the committed lockfile (same as CI:
# `bun install --frozen-lockfile`), so the shipped image matches the
# tested tree. Runtime is Node 22 (matches .nvmrc; Node 20 is EOL).
FROM oven/bun:1 AS deps
WORKDIR /app
COPY package.json bun.lock ./
RUN bun install --frozen-lockfile

FROM oven/bun:1 AS builder
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .
# Rewrites are baked at build time — BACKEND_URL must exist before build
# so the standalone manifest proxies /api/* to the backend service.
ARG BACKEND_URL=http://backend:8080
ENV BACKEND_URL=$BACKEND_URL
RUN bun run build

FROM node:22-alpine AS runner
WORKDIR /app
ENV NODE_ENV=production
COPY --from=builder /app/.next/standalone ./
COPY --from=builder /app/.next/static ./.next/static
COPY --from=builder /app/public ./public
# Non-root runtime (the official node image ships an unprivileged `node` user);
# Next.js needs write access to its cache directory at runtime.
RUN chown -R node:node /app
USER node
EXPOSE 3000
CMD ["node", "server.js"]
