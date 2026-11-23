# Line Limit Policy (250 lines per source file)

## Scope

Applied across `apps/`, `doc/`, and `infra/` for source-like files:
`*.ts`, `*.tsx`, `*.js`, `*.jsx`, `*.mjs`, `*.json`, `*.md`, `*.sql`, `*.prisma`.

Generated directories (`node_modules`, `.next`, `dist`, `build`) are excluded.

## Result

All application code files are now at or below 250 lines.

Large files were split into thin entry points plus modules while preserving
public import paths and behavior. Examples:

- `apps/web/src/components/hrms/landing.tsx` → `landing/` modules
- `apps/web/src/components/hrms/auth-views.tsx` → `auth/` modules
- `apps/web/src/components/hrms/primitives.tsx` → `primitives/` modules
- `apps/web/src/components/hrms/tenant-*.tsx` → matching `tenant-*/` modules
- `apps/web/src/components/ui/sidebar.tsx`, `chart.tsx`, `menubar.tsx` → matching folders
- `apps/web/src/lib/server/otp.ts` → `otp/` modules
- `apps/web/src/lib/payroll-engine.ts` → `payroll-engine/` modules
- `apps/web/prisma/seed.ts` → `seed/` modules
- `apps/mobile/src/screens/LoginScreen.tsx` and `HomeScreen.tsx` → screen modules
- `doc/TASKS.md` → `doc/tasks/` parts

## Exceptions

Two Prisma schema files remain above 250 lines:

- `apps/web/prisma/schema.prisma` (584 lines)
- `apps/web/prisma/schema.postgres.prisma` (793 lines)

Prisma CLI expects a single schema document per generator/source. Splitting
these into multiple files would break `prisma generate`, `prisma db push`, and
the Docker/runtime build scripts. They are therefore treated as declarative
schema documents, not application source files.

## Verification

- `bun run build`: passes
- `bun run lint`: 0 errors, 6 pre-existing warnings
- LOC scan: only the two documented Prisma schema exceptions exceed 250 lines
