# WorkZenHR

Multi-tenant HRMS for Indian companies: employee records, attendance, leave,
payroll (PF/ESI/PT/TDS), recruitment, performance, documents and a platform
console - one Next.js frontend plus a Spring Boot modular-monolith backend.

Production runs on AWS ECS (`workzenhr.in`, tenant workspaces on
`{slug}.workzenhr.in`, the operator console on `platform.workzenhr.in`).

## Layout

```
frontend/   Next.js 16 + React 19 + Tailwind 4 - the whole UI (single SPA shell)
  src/app/          the one app route (/), /spa shell, server-rendered marketing + legal pages
  src/components/   shared UI primitives, layout shell, dashboard/table/chart components
  src/modules/      20 feature modules (ui/ + services/ + types per module)
  src/shared/       cross-module utils, permissions, tenant host topology, middleware (API client)
  src/config/       app identity + canonical site URL
backend/    Java 25 + Spring Boot 3.5.16 modular monolith
  src/main/java/com/workzenhr/
    common/         shared kernel (ApiResponse, error codes, exception handler)
    modules/        20 business modules, each api/ -> application/ -> domain/ -> infrastructure/
                    (auth is the FOUNDATION module: sessions, identity, MFA, password reset)
    platform/       tenant/ (host resolution + context) · infrastructure/ (mail, web) · worker/
  src/main/resources/db/migration/   Flyway schema (V1..V50)
infra/      docker compose + Caddy (local/staging), ECS task-def snapshots, IAM policy
deploy/     deploy-ecs.sh - the single production deploy implementation
tools/      biometric-connector (on-prem punch bridge)
docs/       architecture, product, engineering, domain, module specs, reports, plans
```

Full map: `DIRECTORY_TREE.md`. Release history: `CHANGELOG.md`.

## Run locally

Frontend (needs Node 20+ / Bun):

```bash
cd frontend
bun install && bun run dev     # http://localhost:3000
```

Backend (needs JDK 25, PostgreSQL, Redis):

```bash
cd backend
.\mvnw.cmd spring-boot:run     # http://localhost:8080, Flyway migrates on boot
```

Or bring up the whole stack (frontend + backend + Postgres + Redis + Caddy):

```bash
cp .env.example .env          # fill local values
docker compose -f infra/docker/docker-compose.yml up --build
```

## Test

```bash
cd frontend && bun test && npx tsc --noEmit && npx eslint .
cd backend  && .\mvnw.cmd test     # unit + ArchUnit boundary + integration suites
```

## Deploy

Push to `main` -> CI -> Deploy (ECS), which builds both images, rolls the
services and tags the deployed commit. Manual: `deploy/deploy-ecs.sh <tag>`.
Details: `infra/README.md`.

## Conventions

1. **Frontend is UI only** - no backend services/repositories under `frontend/src`.
2. **Backend is a modular monolith** - a module may only import foundation
   (`common`, `modules.auth`, `platform.*`); ArchUnit enforces it.
3. **Deployment lives apart** - infra config in `infra/`, deploy entrypoints in `deploy/`.
4. **Docs are grouped** - architecture/product/engineering/domain/reports/modules.
5. **Secrets never enter the repo** - `.env.example` placeholders only.
