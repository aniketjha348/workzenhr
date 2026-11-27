# `apps/web` — the WorkZenHR application

One Next.js application serves all three surfaces. There are no sibling apps: the
marketing site, the platform console and the tenant workspace are routes in this
codebase, and the host header decides which one a request gets.

| Surface | Host (production) | Host (local) | Entry |
|---|---|---|---|
| Marketing + auth | `www.workzenhr.in`, `workzenhr.in` | `localhost:3000` | `src/app/page.tsx`, `login/`, `signup/` |
| Platform console | `admin.workzenhr.in` | `admin.localhost:3000` | `src/app/page.tsx` with `initialSection="admin"` |
| Tenant workspace | `{slug}.workzenhr.in` | `{slug}.localhost:3000` | `src/app/page.tsx` with `initialSection="app"` |

## Stack

| Layer | Choice |
|---|---|
| Framework | Next.js 16.4 App Router, React 19, TypeScript 5.9 |
| Styling | Tailwind CSS v4 (`@theme` in `globals.css`), shadcn/Radix primitives |
| Data | Prisma 6.19 — PostgreSQL in production, SQLite for dev/test |
| Validation | Zod 4 |
| Client data | TanStack Query + TanStack Table |
| Jobs | BullMQ + ioredis (`src/worker.ts`) |
| Files | S3 (`@aws-sdk/client-s3`), local fallback in dev |
| Payments | Razorpay orders + signed webhook |
| Mail/OTP | nodemailer (SMTP), SES + End User Messaging |

## Layout

```
src/
  app/                 # 16 routes (marketing, auth, ui-kit) + api/v1 handlers
  components/hrms/     # surface implementations: landing/, auth/, tenant-*, platform-*
  components/ui/       # shadcn/radix primitives
  lib/                 # rbac, plans, statutory defaults, payroll-engine/, client helpers
  lib/server/          # auth, api pipeline, provisioning, billing, storage, redis, mail
  proxy.ts             # host routing: / -> /login on admin and tenant hosts
  worker.ts            # BullMQ worker: payroll processing + orphan sweep
prisma/                # schema.prisma (SQLite), schema.postgres.prisma, migrations/, seed/
tests/                 # 30 bun:test suites
```

### Routes

`/`, `/features`, `/pricing`, `/finder`, `/compliance`, `/security`, `/faq`,
`/changelog`, `/privacy`, `/terms`, `/login`, `/signup`, `/forgot-password`,
`/reset-password`, `/invite/accept`, `/ui-kit`.

Every workspace and console route renders the same `/` page with an
`initialSection`; the client derives a virtual route from the host plus pathname.
Legacy `#/...` URLs are still parsed for cross-subdomain links but no longer drive
routing. Details in [doc/ARCHITECTURE.md](../../doc/ARCHITECTURE.md).

## Scripts

Run from this directory (or via the root `package.json` wrappers):

| Command | Does |
|---|---|
| `bun run dev` | Dev server on `http://localhost:3000` |
| `bun run build` | `next build` (standalone output), then copies `static/` and `public/` into `.next/standalone` |
| `bun run start` | Runs the standalone server |
| `bun run lint` | ESLint |
| `bun run typecheck` | `tsc --noEmit` |
| `bun test tests/` | 30 `bun:test` suites |
| `bun run db:generate` | Prisma client from the **Postgres** schema |
| `bun run db:migrate:dev` | Create/apply a migration in development |
| `bun run db:migrate:deploy` | Apply pending migrations (deploy) |
| `bun run db:baseline` | Mark `0_init` as applied on a database that already has the schema |
| `bun run worker` | Start the BullMQ worker locally |
| `bun run worker:build` | Bundle the worker to `dist/worker.mjs` (used by the Docker image) |
| `bun run documents:migrate:s3` | Move locally stored documents into S3 |

## Environment

Required in production (the process refuses to boot without them, see
`src/instrumentation.ts`): `DATABASE_URL`, `PLATFORM_DATABASE_URL`,
`SESSION_SECRET`, `REDIS_URL`, `S3_BUCKET_NAME`, `NEXT_PUBLIC_APP_ROOT_DOMAIN`.

Conditionally required: `RAZORPAY_KEY_ID`/`_KEY_SECRET`/`_WEBHOOK_SECRET` when
`RAZORPAY_MOCK` is not `true`; `OTP_AWS_SES_REGION` or `AWS_REGION` when
`OTP_DEMO_MODE` is not `true`; `SMTP_*` for mail; `CRON_SECRET` for the
maintenance endpoint; `TRUSTED_PROXY_HOPS` so rate limits key on the real client
IP. Refused in production: `RAZORPAY_MOCK=true`, `OTP_DEMO_MODE=true`,
`ALLOW_VIRTUAL_HOST_HEADER=true`.

`DATABASE_URL` (tenant role) and `PLATFORM_DATABASE_URL` (bypass role) must not be
the same connection string — the guard checks it at boot.

## Database workflow

Against PostgreSQL (production, or a local database you point `DATABASE_URL` at):

```bash
bun install
bun run db:generate            # client from schema.postgres.prisma
bun run db:migrate:deploy      # 11 migrations, ending at 10_attendance_selfie
bun run --cwd ../.. db:seed    # tenants acme / technova / northwind + platform staff
```

Against SQLite, which is what `.env.example` defaults to (`file:./db/custom.db`)
and what the test suite uses:

```bash
bunx prisma db push --schema prisma/schema.prisma   # create/sync the SQLite file
bun prisma/seed.ts                                  # or: bun run --cwd ../.. db:seed
```

Generating the client from the wrong schema is the usual failure: the SQLite
client rejects a `postgresql://` URL and the PostgreSQL client rejects `file:`.
Migrations are PostgreSQL-only, so the SQLite database is created by `db push`,
not by `migrate deploy`.

Existing PostgreSQL database that predates the migration history: `bun run
db:baseline` first, then `db:migrate:deploy`.

## Seeded logins

| Account | Password | Surface |
|---|---|---|
| `admin@workzenhr.in` | `SuperAdmin@123` | Platform |
| `support@workzenhr.in` | `Support@123` | Platform |
| `finance@workzenhr.in` | `Finance@123` | Platform |
| `owner@acme.com` | `Acme@123` | Tenant (`acme`) |
| `employee@acme.com` | `Acme@123` | Tenant ESS (`acme`) |

`technova` is seeded `TRIALING`, `northwind` `SUSPENDED` — useful for testing
lifecycle guards.

## Mobile

`apps/mobile` is an Expo client that talks to this API. It has no cookie jar, so it
sends `x-workzen-client: mobile` and receives the session token in the login
response body. See [../mobile/README.md](../mobile/README.md).

## Documentation

Start at [doc/README.md](../../doc/README.md). The agent-facing conventions for
this directory are in [AGENTS.md](AGENTS.md).
