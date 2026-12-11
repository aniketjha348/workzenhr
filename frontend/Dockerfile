# WorkZenHR frontend (Next.js standalone output — next.config.ts: output "standalone")
FROM node:20-alpine AS deps
WORKDIR /app
COPY package.json ./
RUN npm install

FROM node:20-alpine AS builder
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .
# Rewrites are baked at build time — BACKEND_URL must exist before build
# so the standalone manifest proxies /api/* to the backend service.
ARG BACKEND_URL=http://backend:8080
ENV BACKEND_URL=$BACKEND_URL
RUN npm run build

FROM node:20-alpine AS runner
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
