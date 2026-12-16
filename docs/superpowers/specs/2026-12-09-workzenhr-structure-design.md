# WorkZenHR — Frontend / Backend Structure Split (Design)

Date: 2026-12-09
Source: `D:\hrms` (Next.js monolith) → Target: `D:\workzenhr` (khali folder)

## Intent & Why

`D:\hrms\src` ek hi Next.js app hai — ek hi `package.json`. Frontend aur backend
ka separation top-level folders par nahi, **module ke andar** hai:

```
src/modules/<module>/
  ui/            <- Frontend (pages, forms, tables)
  api/           <- Backend (route handlers)
  services/      <- Backend (business logic)   (*.server / *.client marked)
  repositories/  <- Backend (database access)
  validators/    <- Backend (input validation, zod)
  calculators/   <- Backend (payroll engine etc., kuch pure hisse UI use karta hai)
src/
  app/           <- Pages + patli API route wiring (app/api/) dono
  components/    <- Frontend (shared UI)
  config/        <- Backend settings (env.ts) + app.ts (UI bhi use karta hai)
  infrastructure/<- Backend (database, redis, queue, email, storage)
  workers/, worker.ts <- Backend (background jobs)
  shared/        <- Dono ke liye common (tenant, permissions, utils, middleware)
```

Java (Spring Boot) migration ke baad physical separation hoga: `ui/` Next.js me
rahega, `api/ + services/ + repositories/ + infrastructure/ + workers/` Spring
Boot project me jayenge. Is step ka kaam **sirf frontend code** nayi structure
me lana hai; backend naya Spring Boot skeleton hoga (purana TS backend copy nahi hoga).

## Goals

- `D:\workzenhr\frontend\` me sirf frontend code: `src/app` (bina `app/api`),
  `src/components`, `src/modules/*/ui`, saath me UI ki dependency-closure wali
  files (shared utils/types/permissions, `config/app`, module `types.ts`,
  client/pure service files jaise `session-store.client`, payroll calculators
  jinhe UI import karta hai).
- Root configs jo frontend ke liye zaroori hain: `package.json`, `next.config.ts`,
  `tsconfig.json`, `postcss.config.mjs`, `eslint.config.mjs`, `components.json`,
  `public/`.
- `backend\` Spring Boot skeleton: `pom.xml` + `src/main/java/com/workzenhr/...`
  package folders (auth, tenant, payroll, employees, attendance, leave,
  recruitment, baaki modules, infrastructure, worker) — har package me
  `package-info.java` placeholder.
- `deploy\` — `docker-compose.yml` (frontend + backend + postgres + redis) aur
  `Caddyfile` (`/api/*` → backend, baaki → frontend).
- `docs\` — ye design doc + migration mapping.

## Non-goals (is step me nahi)

- Spring Boot business logic likhna, purane `services/repositories/api` ko Java me port karna.
- Frontend ke API calls ko Spring Boot se jodna (calls `/api/...` hi rahenge, backend banne par kaam karenge).
- `package.json` se backend dependencies (prisma, bullmq, ioredis, aws-sdk, nodemailer) hatana — ye safai build verify hone ke baad, alag step me hogi taaki tootna pakda ja sake.
- Prisma schema, DB migrations, tests, scripts copy karna.

## Approaches considered

1. **Pura copy pehle, UI-safai baad me** — `frontend/src` = hu-ba-hu `D:\hrms\src`.
   Safe build, lekin frontend me backend code bhi aa jata; user ne "sirf frontend
   code" kaha, isliye reject.
2. **Sirf UI (dependency closure ke saath) — CHUNA GAYA.** Seeds: `app` (minus
   `api/`), `components`, `modules/*/ui`. Closure follow karke sirf wahi
   shared/types/client/pure files li jayengi jo UI asal me import karta hai.
   Excluded: `infrastructure/`, `workers/`, `worker.ts`, `instrumentation*`,
   `app/api/`, `modules/*/api`, `modules/*/repositories`, `*.server.*` files,
   `config/env.ts`, module `index.ts` barrels (agar closure me aaye to flag).
   Tradeoff: kuch imports toot sakte hain — typecheck/build se verify karke closure fix hoga.
3. Hybrid (pura copy minus infrastructure/workers) — na saaf structure, na poori
   safety; reject.

## Key evidence (recon, D:\hrms\src)

- 20 modules: approvals, assets, attendance, auth, billing, communications,
  documents, employees, expenses, leave, lifecycle, marketing, notifications,
  payroll, performance, platform-admin, recruitment, reports, settings,
  tenant-workspace.
- UI imports: `@/components` ~1170, `@/shared/*` ~412 (utils 239, middleware 130
  — zyadatar `client-api.client.ts`), `@/modules/*` ~330 (types, ui, aur client
  services), `@/config/app` 5.
- UI koi `repositories/` ya `*.server` service import nahi karta (grep: no hits
  in `ui/*.tsx`). Sirf `session-store.client` (58), `module-catalog`,
  `approval-chain`, `recruitment-logic`, `navigation`, `command-palette-store.client`
  aur payroll calculators (11) jaise pure/client hisse import hote hain.
- `next.config.ts` ko `src/shared/constants/spa-routes` chahiye — closure me aayegi.

## Constraints

- Target `D:\workzenhr` khali hai; source `D:\hrms` ko touch nahi karna (sirf read/copy).
- `@/*` path alias (`tsconfig`) frontend me waisa hi rahe: `@/* -> ./src/*`.
- Copy script se hogi taaki closure dohra kar verify ho sake (koi missing import reh to pakda jaye).

## Builder calls (meri calls, design me darj)

- `package.json`: scripts se `db:*`, `worker*` scripts hatayi aur `build` ko
  sirf `next build` kiya (kyunki `scripts/assemble-standalone.mjs`, prisma,
  worker frontend me nahi hain). Dependencies bhi prune ki gayi (prisma,
  bullmq, ioredis, nodemailer, @aws-sdk) — bare-import audit me frontend src
  se inka ek bhi import nahi mila, isliye same rakhne ke bajaye hataya;
  agar koi dynamic import nikla to typecheck/build pakdega.
- Backend package mapping: hyphen wale module names Java-safe kiye
  (`platform-admin` → `platformadmin`, `tenant-workspace` → `tenantworkspace`);
  plus `common` package nahi banaya — `infrastructure` aur `worker` alag rakhe jaisa user ne diya.
- `pom.xml`: Spring Boot 3.5.16, Java 25 (superseded 2026-12-09: pehle 3.3.5/Java 21 tha;
  latest docs.spring.io check par Boot 3.3.x sirf Java 23 tak supported hai, Boot 3.5.16
  Java 25 tak, Boot 4.2.0 Java 27 tak — isliye Java 25 LTS + Boot 3.5.16 chuna, Boot 4
  ke breaking changes abhi nahi liye), web + validation + data-jpa + security +
  postgresql + redis starter — sirf skeleton dependencies, koi controller/service logic nahi.

## Verification

1. Copy ke baad naye `frontend/src` par closure audit dobara: koi import aisi
   file par to nahi jo copy nahi hui, koi `*.server` / `infrastructure` import to UI se nahi.
2. `frontend` me install + `typecheck` (tsc --noEmit); mumkin ho to `next build`.
   Failures ko closure fix karke dobara run karna.
3. File/count report: source `ui` files vs frontend me aayi `ui` files barabar honi chahiye.

### Results (2026-12-09, executed)

- Closure copy: 422 files (`frontend/src`), 0 excluded hits, 0 unresolved imports.
  Koi `*.server`, `infrastructure/`, `workers/`, `app/api` frontend me nahi aaya.
- UI count: source 284 files == frontend 284 files (saare modules ke `ui/` poore).
- Bare-import audit: saare packages `package.json` me present, backend deps ke 0 imports.
- `bun install` (428 packages) → `bun run typecheck` exit 0 → `bun run build` exit 0.
  Build routes: `/`, `/_not-found`, `/icon.svg`, `/opengraph-image`, `/robots.txt`,
  `/sitemap.xml`, `/twitter-image` — koi `/api` route nahi (jaisa chahiye tha).
- `backend/pom.xml` well-formed XML verified; 23 packages ke `package-info.java` exist.
- `deploy/docker-compose.yml` YAML parse OK: services frontend, backend, postgres, redis.
