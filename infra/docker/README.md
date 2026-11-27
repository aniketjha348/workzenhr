# Docker deployment

A six-service Compose stack and the production image it runs. Everything is built
from the repository root, because the image needs `apps/web` and `infra/docker`
together.

## Services

| Service | Image / build | Role |
|---|---|---|
| `migrate` | same image, `target: builder` | Runs `prisma migrate deploy` once, then exits. Uses the **owner** role because DDL needs it |
| `web` | same image (runner) | Next.js standalone server on 3000. Bound to `127.0.0.1:3000` |
| `worker` | same image, `entrypoint: node /app/worker.mjs` | BullMQ consumer for payroll and the orphan sweep. No ports |
| `postgres` | `postgres:16-alpine` | Database. Bound to `127.0.0.1:5432` |
| `redis` | `redis:7-alpine` | Rate limits, queue backend, cache. AOF on, 256 MB, `allkeys-lru` |
| `caddy` | `caddy:2-alpine` | Reverse proxy on 80/443, wildcard vhosts, TLS |

`web` waits for `postgres` and `redis` to be healthy, and for `migrate` to exit 0.
`caddy` waits for `web` to be healthy, so the proxy never fronts a booting app.

## First run

```bash
cd infra/docker
cp .env.example .env
# edit: POSTGRES_PASSWORD, APP_DB_PASSWORD, SESSION_SECRET (>= 32 chars)
docker compose up -d --build
docker compose ps            # migrate: exited (0); web/worker/postgres/redis/caddy: running
docker compose logs -f web
```

Compose refuses to start without the three required values (they are referenced with
`:?`), so a missing password is a startup error, not a runtime mystery.

The application's own boot check is stricter (`apps/web/src/instrumentation.ts`,
production only). A production image refuses to start when:

- `RAZORPAY_MOCK=true` or `OTP_DEMO_MODE=true` - refused on purpose
- `RAZORPAY_MOCK=false` and a key is missing
- neither `S3_BUCKET_NAME` nor `ALLOW_LOCAL_DOCUMENT_STORAGE=true`
- neither `OTP_AWS_SES_REGION` nor `AWS_REGION`

`NODE_ENV` is inlined into the server bundle at build time, so setting it to
`development` at runtime does **not** relax any of this. The shipped `.env.example`
therefore describes a profile that boots: local document storage on (compose itself
keeps it off, so a deployment without a bucket fails loudly), a placeholder
SES region, and `RAZORPAY_MOCK`/`OTP_DEMO_MODE` left unset (empty skips the key
requirement; `false` would make the keys mandatory). OTP delivery will still fail
until real AWS credentials exist - use `bun run dev` for OTP/mock-payment demos.

Then browse `http://acme.localhost:3000` (tenant) and
`http://admin.localhost:3000` (platform console). Wildcard `*.localhost` resolves
to 127.0.0.1 in Chrome and Edge; Firefox needs `network.dns.localDomains`.

Helper scripts from the repository root: `bun run docker:up`, `docker:status`,
`docker:logs`, `docker:migrate`, `docker:down`.

## Two database roles

| Variable | Points at | Why |
|---|---|---|
| `DATABASE_URL` | `workzen_app` (created on first boot) | Non-owner, no `BYPASSRLS`, so every tenant query is subject to RLS |
| `PLATFORM_DATABASE_URL` | `workzen_user` (owner) | Auth and platform reads happen before a tenant context exists |

`init/10-rls-app-role.sh` runs only against an empty data volume - Postgres ignores
`docker-entrypoint-initdb.d` once the cluster exists. Recreating the role means
either editing that script and starting from a fresh volume, or running its SQL by
hand.

## The image

`Dockerfile`, three stages, `node:22.14.0-alpine` plus a Bun binary copied from
`oven/bun:1.4.4-alpine`:

1. **deps** - copies only `package.json`, `bun.lock`, and `schema.postgres.prisma`
   (renamed to `prisma/schema.prisma`), then `bun install --frozen-lockfile`. The
   SQLite schema is deliberately not used here: production tables are lowercase
   snake_case via `@@map`, and the SQLite schema is unmapped.
2. **builder** - `prisma generate`, then `next build` with `output: standalone`, then
   copies `.next/static` and `public` into the standalone tree and deletes the
   Prisma WASM engines (`@prisma/client/runtime/query_engine_bg.*`, ~29 MB of
   per-vendor base64 engines a Node runtime never loads), then bundles the
   worker with `bun build src/worker.ts --target=node --outfile=dist/worker.mjs
   --external @prisma/client`. Everything else (bullmq, ioredis and their own
   dependencies) is inlined. Keeping them external was the earlier design and it
   produced a `worker.mjs` that died at startup with `Cannot find module 'tslib'`:
   the standalone `node_modules` only carries what Next traced, and the hand-copied
   package directories never included their transitive deps.
3. **runner** - standalone output, `prisma/`, `worker.mjs`, a writable
   `/app/.next/cache` (Next writes optimized images and ISR payloads there; without
   it the first such request fails with `EACCES` under uid 1001), and the local
   document directory. Runs as `nextjs` (uid 1001). `HEALTHCHECK` hits the public
   liveness endpoint `/api/v1/platform/health` with Node's own fetch against
   `127.0.0.1`, so it does not depend on curl surviving in the base image.

`NEXT_PUBLIC_APP_ROOT_DOMAIN`, `NEXT_PUBLIC_APP_URL` and `NEXT_PUBLIC_OTP_DEMO_MODE`
are **build** args - they are inlined into the client bundle. Changing the domain
requires a rebuild, not a restart.

`entrypoint.sh` does not migrate or seed. With no arguments it prints a notice and
execs `server.js`; with arguments it `exec`s them instead. That second branch is
load-bearing on ECS: a task definition that sets `command` overrides CMD but leaves
the ENTRYPOINT in place, so ignoring the arguments started a second web server
inside the `worker` container, which died on `EADDRINUSE` and left payroll runs
queued. Compose uses `command:` for the same reason, so both paths are one code
path.
Schema changes belong to the `migrate` service.

Build context is the repository root. The effective ignore file is the **root**
`.dockerignore` (it excludes `.env*`, `apps/mobile`, `infra/terraform`, `tests`);
`infra/docker/.dockerignore` is not read because the context root is two levels up.

## Caddy

Two site blocks:

- `http://localhost, http://*.localhost` - plain HTTP for local work, no
  certificate warnings.
- `{$APP_DOMAIN:workzenhr.in}` and `*.{$APP_DOMAIN}` - production, HSTS preload,
  automatic TLS (point DNS at the host; wildcard certificates need a DNS challenge
  or Cloudflare in front).

Both import the same snippets (`secure_headers`, `static_cache`, `upstream`), so the
hardening set cannot drift between them. Compression (`zstd`, then `gzip`) is on,
`/_next/static/*` is served `max-age=31536000, immutable` (filenames are content
hashed), upstream dial times out in 5s, response headers in 120s, and responses
stream instead of buffering.

Caddy sets `X-Forwarded-For`, `X-Forwarded-Proto` and `X-Forwarded-Host` itself and
appends to an incoming `X-Forwarded-For` chain; overriding them with `{remote_host}`
breaks the chain the app walks. It does add `X-Real-IP`, which the app reads as a
fallback. Set `TRUSTED_PROXY_HOPS=1` in this topology, otherwise every rate limit
keys on the proxy address.

## Limits

Every service has a `deploy.resources.limits` cap (web 2 CPU / 2 GB, worker 1 / 1 GB,
Postgres 2 / 2 GB, Redis 0.5 / 512 MB, Caddy 1 / 256 MB) and shares the `x-logging`
anchor (10 MB x 3 files), so one runaway process cannot take the host down or fill
the disk with logs. `postgres` runs with `max_connections=200`: the Prisma pools
alone reserve 80, so the stock 100 leaves no room for psql or a backup session.
`worker` gets a 60s stop grace period so a payroll run can commit instead of being
killed mid-transaction; `web` gets 30s for in-flight requests.

## Production notes

- `AUTH_COOKIE_SECURE=true` and `COOKIE_DOMAIN=.workzenhr.in` in a real deployment.
- `RAZORPAY_MOCK=false`, `OTP_DEMO_MODE=false`, `ALLOW_LOCAL_DOCUMENT_STORAGE=false`.
- `S3_BUCKET_NAME` (plus `S3_REGION`, optional `S3_ENDPOINT`) for document storage.
- `.env.production` is a template of the production variables and is gitignored
  (`**/.env.*`, with `!**/.env.example`). Never bake it into an image; secrets
  belong in a secret store.
