# WorkZenHR Structure (Frontend-only Copy) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.
> Execution choice for this run: Native (user instructed direct execution: "tumhe pehle ye folder structure bana hai").

**Goal:** D:\hrms\src se sirf frontend code D:\workzenhr\frontend me lana + backend/deploy/docs skeleton banana.

**Architecture:** Seed folders (app minus api/, components/, modules/*/ui) se dependency-closure copy script chalegi; excluded zones (infrastructure, workers, api, repositories, *.server, env) kabhi copy nahi honge. Baaki skeleton files haath se likhi jayengi.

**Tech Stack:** Next.js 16 / React 19 / TS (frontend, source se), Spring Boot 3 skeleton (backend), Docker Compose + Caddy (deploy)

**Spec:** docs/superpowers/specs/2026-12-09-workzenhr-structure-design.md

## Global Constraints

- Source D:\hrms read-only; kuch modify/delete nahi.
- `@/* -> ./src/*` alias same rahega.
- Excluded: src/infrastructure/**, src/workers/**, src/worker.ts, src/instrumentation*.ts, src/app/api/**, src/modules/*/api/**, src/modules/*/repositories/**, **/*.server.ts(x), src/config/env.ts, prisma/, db/, tests/, scripts/, node_modules/, .next/
- Allowed closure extras: src/shared/** (non-server), src/config/app.ts, src/modules/*/types.ts, validators/calculators/services-client files jo UI import kare.

## Review Focus

- UI kisi *.server file ko import kare to build fail hoga — closure audit me flag, copy me exclude.
- app/page.tsx SPA entry server-only imports laaye to typecheck pakdega.
- next.config.ts ka spa-routes import missing ho to build rukega — shared/constants closure me aana chahiye.
- package.json scripts me missing files (prisma/worker/assemble script) reference ho to build script fail — scripts sanitize karna.
- Module index.ts barrel copy ho jaye to server services kheech layega — barrel exclude, sirf direct imports copy.

---

### Task 1: Folder structure + frontend closure copy

**Files:**
- Create: `frontend/src/**` (closure copy from D:\hrms\src)
- Create: `frontend/{package.json,next.config.ts,tsconfig.json,postcss.config.mjs,eslint.config.mjs,components.json,public/**}`

- [x] **Step 1:** Copy script likho: seeds app(!api), components, modules/*/ui; BFS imports resolve (@/, relative, extensions/index); excluded zones skip + log.
- [x] **Step 2:** Script chalao, excluded-hit log dekho (UI se koi server import aaya to note karo).
- [x] **Step 3:** Root configs + public copy karo; package.json scripts sanitize karo (db/worker scripts hatao, build = `next build`), dependencies same rakho.
- [x] **Step 4:** Verify: source ui file count == frontend ui file count; closure audit frontend par dobara chalao — missing internal imports 0 hone chahiye.

### Task 2: Backend Spring Boot skeleton

**Files:**
- Create: `backend/pom.xml`
- Create: `backend/src/main/java/com/workzenhr/<pkg>/package-info.java` for pkg in auth, tenant, employees, payroll, attendance, leave, recruitment, approvals, assets, billing, communications, documents, expenses, lifecycle, marketing, notifications, performance, platformadmin, reports, settings, tenantworkspace, infrastructure, worker
- Create: `backend/src/main/resources/application.yml` (placeholder, env-driven)

- [x] **Step 1:** pom.xml likho (Spring Boot 3.3.x, Java 21, web/validation/data-jpa/security/postgres/redis starters).
- [x] **Step 2:** Saare package-info.java banao, har me TODO comment: source module kaunsa hai (api/services/repositories yahan aayenge).
- [x] **Step 3:** Verify: har package folder exist karta hai, pom well-formed XML hai.

### Task 3: Deploy skeleton

**Files:**
- Create: `deploy/docker-compose.yml` (frontend, backend, postgres, redis)
- Create: `deploy/Caddyfile` (/api/* -> backend:8080, baaki frontend:3000)

- [x] **Step 1:** docker-compose.yml likho with build contexts ../frontend, ../backend, healthcheck placeholders, named volumes.
- [x] **Step 2:** Caddyfile likho.
- [x] **Step 3:** Verify: `docker compose config` (agar docker available ho) warna YAML eyeball + structure check.

### Task 4: Docs + root README + verification

**Files:**
- Create: `README.md` (root structure + kya kahan jayega)
- Create: `docs/reports/MIGRATION.md` (ui -> frontend, api/services/repo/infra -> Spring mapping table)

- [x] **Step 1:** README + MIGRATION likho.
- [x] **Step 2:** Frontend verify: `bun install` (ya npm) + `bunx tsc --noEmit` frontend me chalao; errors aaye to closure fix karke dobara.
- [x] **Step 3:** Root tree print karke final report do (counts, excluded list, build result).

## Self-Review

- Spec coverage: frontend copy (T1), backend skeleton (T2), deploy (T3), docs+verify (T4) — saare spec goals covered, koi gap nahi.
- Step scan: har step ek action + checkable result; koi TBD nahi (package list T2 me exact hai, modules source se exact hain).
- Review Focus items: server-import (T1 Step2/4), spa-routes (T1 closure), barrel (T1 exclude), package scripts (T1 Step3), build fail (T4 Step2) — har ek ka test/task hai.
