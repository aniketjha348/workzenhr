# WorkZenHR

`D:\hrms` (Next.js monolith) se nayi physical structure me split. Pehla step:
**sirf frontend code** laya gaya hai; backend naya Spring Boot hoga.

```
frontend/   Next.js frontend — D:\hrms\src se sirf UI wala hissa (closure copy)
  src/app/        pages, layout, marketing site (app/api NAHI — wo backend tha)
  src/components/ shared UI (button, dialog, table, sidebar…)
  src/modules/*/ui/  har module ke pages/forms/tables
  src/shared/     dono ke common bits jo UI import karta hai (utils, permissions, types…)
  src/config/     sirf app.ts (env.ts backend hai, nahi aaya)
  public/, package.json, next.config.ts, tsconfig.json …

backend/    Spring Boot modular monolith (Java 25 + Boot 3.5.16) — 20 modules, contracts + zyada tar impls ready
  pom.xml · mvnw.cmd
  src/main/java/com/workzenhr/
    common/        shared kernel (ApiResponse, error codes)
    modules/       auth/ employees/ payroll/ attendance/ leave/ recruitment/
                   approvals/ assets/ billing/ communications/ documents/ expenses/
                   lifecycle/ marketing/ notifications/ performance/ platformadmin/
                   reports/ settings/ tenantworkspace/
                   (har module: api/ application/ domain/ infrastructure/)
    platform/      tenant/ (resolutor) · infrastructure/ · worker/

deploy/     docker-compose.yml (frontend + backend + postgres + redis + caddy), Caddyfile (/api/* → backend, baaki → frontend)
docs/       TASKS tracker, architecture/product/engineering/domain/reports/modules grouped docs
            (poora map: DIRECTORY_TREE.md)
```

## Frontend chalana

```bash
cd frontend
bun install   # ya npm install
bun run dev   # http://localhost:3000
```

Note: frontend ke API calls (`/api/v1/...`) abhi Spring Boot backend par
jayenge jab wo banega. Abhi ke liye pages ka UI/build verify hota hai;
data calls ke liye backend (purana Next.js API) hi jawab deta tha —
wo is repo me nahi laya gaya (sirf frontend code lane ka scope tha).

## Backend (modular skeleton — 20 modules)

Java 25 + Spring Boot 3.5.16. Har module self-contained hai
(`api → application → domain → infrastructure`), 237 endpoints ke contracts
ready hain; service implementations agle phase me module-wise aayenge.
Architecture + boundary rules: `docs/architecture/BACKEND_ARCHITECTURE.md`, integration report:
`docs/reports/INTEGRATION_REPORT.md`, per-module specs: `docs/modules/`.

```bash
cd backend
.\mvnw.cmd test            # compile + module boundary (ArchUnit) test
# Backend ab boot hota hai (Wave G): `.\mvnw.cmd spring-boot:run` — DB + Redis chahiye.
# Payroll run computation §3.8H statutory review tak explicitly refused (501) hai — docs/reports/WAVE_G_REPORT.md
# .\mvnw.cmd spring-boot:run -Dspring-boot.run.arguments=--spring.main.lazy-initialization=true
```

Schema: Flyway startup par `src/main/resources/db/migration/V1__baseline.sql`
(67 tables, 67 entities se generate) apply karta hai, phir Hibernate
`ddl-auto: validate` mapping check karta hai. Naya schema change = naya forward
migration (V2+), `V1` edit nahi. Regenerate/verify kaise karein:
`docs/architecture/DATABASE_DESIGN.md` §9.

## Deploy

```bash
cd deploy
docker compose up --build
```

## Kya kahan jayega (Java migration)

| Purana (D:\hrms\src) | Naya ghar |
|---|---|
| `modules/*/ui`, `app` (pages), `components` | `frontend/src/…` (aa gaya) |
| `modules/*/api`, `services`, `repositories`, `validators`, `calculators` | `backend/…/<module>/` (port hoga) |
| `infrastructure/**`, `config/env.ts`, `shared/**/*.server`, `shared/tenant/*.server` | `backend/…/infrastructure`, `backend/…/tenant`, `backend/…/auth` |
| `workers/**`, `worker.ts`, `instrumentation*` | `backend/…/worker` |
| `shared/**` (non-server), module `types.ts`, client stores (`session-store.client`…) | `frontend/src/…` (closure me aa gaya) + Java DTOs baad me backend me banenge |

Details: `docs/reports/MIGRATION.md`, design: `docs/superpowers/specs/2026-12-09-workzenhr-structure-design.md`
