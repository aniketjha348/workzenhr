# Migration mapping — D:\hrms\src → D:\workzenhr

## Kaunsa hissa kahan gaya

### Frontend me aaya (sirf frontend code) — `frontend/src/`
- `app/` — **bina `app/api/`** (pages, layout, globals.css, metadata routes)
- `components/**` — pura
- `modules/<har module>/ui/**` — 20 modules: approvals, assets, attendance, auth,
  billing, communications, documents, employees, expenses, leave, lifecycle,
  marketing, notifications, payroll, performance, platform-admin, recruitment,
  reports, settings, tenant-workspace
- Dependency closure extras (69 files) jo UI asal me import karta hai:
  - `shared/constants, types, utils, permissions` (non-server), `shared/tenant/host-topology.ts`,
    `shared/middleware/client-api.client.ts`
  - `config/app.ts`
  - `modules/*/types.ts`
  - client/pure services: `auth/services/session-store.client.ts`,
    `billing/services/module-catalog.ts`, `billing/calculators/pricing-core.ts`,
    `approvals/services/approval-chain.ts`, `recruitment/services/recruitment-logic.ts`,
    `tenant-workspace/services/{navigation,command-palette-store.client}.ts`
  - `payroll/calculators/*` (jinhe payroll UI import karta hai — pure TS math)
  - `marketing/legal-content.ts`
- Root: `public/`, `next.config.ts`, `tsconfig.json`, `postcss.config.mjs`,
  `eslint.config.mjs`, `components.json`, `.nvmrc`, `package.json` (sanitized)

### Nahi aaya (backend tha — Spring Boot me naya banega)
- `app/api/**`, `modules/*/api/**` (route handlers)
- `modules/*/services/*.server.*`, `modules/*/repositories/**`, `modules/*/validators/**`
- `infrastructure/**` (database/prisma, redis, queue/bullmq, email, storage, realtime)
- `workers/**`, `worker.ts`, `instrumentation*.ts`
- `shared/**/*.server.*`, `shared/tenant/*.server.*`, `config/env.ts`
- module `index.ts` barrels, `prisma/`, `db/`, `tests/`, `scripts/`, `.env`

### Backend skeleton me map kiya — `backend/src/main/java/com/workzenhr/`
Har package ke `package-info.java` me uska source module likha hai.
Package naam Java-safe: `platform-admin → platformadmin`, `tenant-workspace → tenantworkspace`.
Alag se: `tenant` (resolution/RLS), `infrastructure`, `worker`.

## package.json changes (frontend)
- Naam: `workzenhr-frontend`
- Hataye gaye backend deps (frontend src me 0 imports — bare-import audit se verify):
  `@prisma/client`, `prisma`, `bullmq`, `ioredis`, `nodemailer`, `@aws-sdk/*`
- Scripts: sirf `dev`, `build` (`next build --webpack`), `start`, `lint`, `typecheck`.
  `db:*`, `worker*`, e2e/test scripts aur `assemble-standalone` step hataya
  (unke files frontend me nahi hain).

## Agla step (is task se bahar)
1. Spring Boot me pehla vertical slice: `auth` + `tenant` (login/session, tenant resolution)
   taaki frontend login asal backend se chale.
2. Phir module-wise: employees → attendance/leave → payroll (engine/calculators) …
3. Har module ke baad frontend ki `/api/v1/...` calls usi endpoint se jodna,
   Caddy `/api/*` → backend:8080 pehle se set hai.
