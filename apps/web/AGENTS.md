<!-- BEGIN:nextjs-agent-rules -->

## This is NOT the Next.js you know

This version has breaking changes — APIs, conventions, and file structure may all differ from your training data. Read the relevant guide in `node_modules/next/dist/docs/` (resolved from this file's directory; in monorepos the `next` package may not be visible from the repo root) before writing any code. Heed deprecation notices.

This block is written and re-added by `next dev` — verify at `node_modules/next/dist/server/lib/generate-agent-files.js`. Removing it from a diff only re-creates the uncommitted change; committing it with your work keeps the tree clean.

<!-- END:nextjs-agent-rules -->

# Working in `apps/web`

Bun for install and scripts; Node 22 for the container runtime. Run commands from
this directory unless a root script is named.

| Task | Command |
|---|---|
| Typecheck | `bun run typecheck` |
| Lint one file | `bunx eslint src/lib/host.ts` |
| Test one suite | `bun test tests/payroll-compliance.test.ts` |
| Test everything | `bun test tests/` |
| Generate client (production schema) | `bunx prisma generate --schema prisma/schema.postgres.prisma` |
| New migration | `bunx prisma migrate dev --schema prisma/schema.postgres.prisma` |
| Apply migrations | `bunx prisma migrate deploy --schema prisma/schema.postgres.prisma` |
| Seed | `bun prisma/seed.ts` |
| Build | `bun run build` |

## Database

- `prisma/schema.postgres.prisma` is the production schema. `prisma/schema.prisma`
  is the SQLite dev/test schema. A model change lands in **both**.
- Production tables are lowercase snake_case via `@@map`; the SQLite schema is
  unmapped. Never generate the client from the SQLite schema for a deploy.
- Migrations live in `prisma/migrations/` and are PostgreSQL-only. A new tenant
  table also needs RLS policies and grants in that migration - see
  `1_hardening_rls` and `doc/POSTGRES_RLS.md`.
- Two clients, in `src/lib/db.ts`: `db` (tenant, RLS-enforced) and `platformDb`
  (bypass). Tenant code uses `db`; `platformDb` is for auth, sessions, the platform
  console and cross-tenant sweeps.
- A new tenant-owned model must be added to `tenantOwnedModels` in `src/lib/db.ts`.
  `tests/implicit-contracts.test.ts` asserts the allowlist matches the schema.

## API routes

- Handlers live in `src/app/api/v1/...`; one `route.ts` per endpoint.
- Wrap handlers with `route()` from `src/lib/server/api.ts` - it applies the origin
  check, cached auth and the tenant context. Inside, use `requireTenant(req, perm)`
  or `requirePlatform(req, role)`.
- Throw `ApiError(status, message, code)`; the wrapper maps it. Use the existing
  code strings (`NO_PERMISSION`, `TENANT_MISMATCH`, `WORKSPACE_REQUIRED`, ...)
  rather than inventing new ones.
- Validate every body and query with Zod; a thrown `ZodError` becomes `422`.

## Front end

- One app, three surfaces. `/` is the App Router entry for all of them; the host
  and `initialSection` decide what renders. Hashes are legacy links only.
- Host routing is `src/proxy.ts`. There is no `middleware.ts`.
- UI primitives: `components/ui/*` (shadcn) and `components/hrms/primitives/*`.
  `components/hrms/primitives.tsx` is the barrel. Status colour comes from
  `StatusBadge`; formatting from `src/lib/client/format.ts`.
- Design tokens are defined once in `src/app/globals.css`. Do not add a second token
  set.

## Tests

`tests/*.test.ts` are `bun:test` suites. Many read source files as text and assert
patterns (route wiring, schema parity, guard presence), so moving or renaming a file
they reference fails the suite - update the assertion, do not delete it.

## Files not to edit

- `.next/`, `next-env.d.ts`, `dist/`, generated Prisma client.
- The `<!-- BEGIN:nextjs-agent-rules -->` block above: generated, re-added on
  `next dev`.

## Reference

| Need | File |
|---|---|
| Architecture | `../../doc/ARCHITECTURE.md` |
| Endpoints | `../../doc/API_SPECIFICATION.md` |
| Schema | `../../doc/DATABASE_DESIGN.md` |
| Security controls | `../../doc/SECURITY.md` |
| Design contract | `../../doc/DESIGN_SYSTEM.md` |
| File size policy | `../../doc/LINE_LIMIT_POLICY.md` |
| App overview | `README.md` |
