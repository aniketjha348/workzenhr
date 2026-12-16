# WorkZenHR — Enterprise Directory Tree

Last reorganized: 2026-12-09 (Wave C docs + Wave D integration, backend renest DONE — 677 tests green).

```
workzenhr/
│
├── README.md                  ← project overview, how to run
├── DIRECTORY_TREE.md          ← this file (map of the repo)
├── .env.example               ← placeholders only ([CONSUMED]/[PLANNED])
├── .gitignore
├── .github/workflows/ci.yml   ← CI: frontend typecheck+build, backend mvn test (Java 25)
│
├── frontend/                  ← Next.js 16 + React 19 + Tailwind 4 (UI only)
│   ├── Dockerfile
│   ├── package.json / bun.lock
│   ├── next.config.ts / tsconfig.json / postcss / eslint / components.json
│   ├── public/
│   └── src/
│       ├── app/               ← pages, layout, marketing (no api/ — backend hai)
│       ├── components/        ← ui/ (shadcn primitives) · shared/ · layout/
│       ├── config/            ← app.ts only (env.ts backend side hai)
│       ├── shared/            ← constants · permissions · types · utils · tenant · middleware(client)
│       └── modules/           ← 20 modules, har ek me sirf ui/
│           ├── employees/ui/ payroll/ui/ attendance/ui/ leave/ui/
│           ├── auth/ui/ billing/ui/ approvals/ui/ assets/ui/
│           ├── communications/ui/ documents/ui/ expenses/ui/ lifecycle/ui/
│           ├── marketing/ui/ notifications/ui/ performance/ui/
│           ├── platform-admin/ui/ recruitment/ui/ reports/ui/
│           ├── settings/ui/ tenant-workspace/ui/
│           └── payroll/calculators/ (pure TS math UI bhi use karta hai)
│
├── backend/                   ← Java 25 + Spring Boot 3.5.16, modular monolith
│   ├── pom.xml · mvnw / mvnw.cmd · .mvn/wrapper/ · Dockerfile
│   └── src/main/java/com/workzenhr/
│       ├── WorkzenhrApplication.java
│       ├── common/            ← shared kernel: ApiResponse, error codes, handler
│       ├── modules/           ← 20 business modules, har ek self-contained, 4 layers:
│       │   │                    api/ → application/ → domain/ → infrastructure/
│       │   │                    (payroll me calculators/ bhi)
│       │   ├── auth/          ← FOUNDATION module: login/session/identity (BCrypt + DB sessions)
│       │   ├── employees/ payroll/ attendance/ leave/ recruitment/
│       │   ├── approvals/ assets/ billing/ communications/ documents/
│       │   ├── expenses/ lifecycle/ marketing/ notifications/ performance/
│       │   └── platformadmin/ reports/ settings/ tenantworkspace/
│       └── platform/          ← FOUNDATION packages
│           ├── tenant/        ← hostname → tenant resolution, context, filter
│           ├── infrastructure/← db/redis/queue/email/storage adapters (target)
│           └── worker/        ← background jobs (daily-ops)
│       └── src/main/resources/application.yml
│       └── src/test/java/com/workzenhr/
│           ├── architecture/  ← ModularArchitectureTest (boundary guard)
│           └── <module>/      ← unit tests per module
│
├── deploy/                    ← Docker + reverse proxy
│   ├── docker-compose.yml     ← frontend + backend + postgres + redis + caddy
│   └── Caddyfile              ← /api/* → backend:8080, baaki → frontend:3000
│
└── docs/                      ← saari documentation, grouped by concern
    ├── TASKS.md               ← live tracker (status + evidence) — yahin se shuru karo
    ├── MASTER_PROMPT.md       ← reusable master prompt + example directory tree (naye agent session ke liye)
    ├── architecture/          ← ARCHITECTURE · BACKEND_ARCHITECTURE · DATABASE_DESIGN · MULTI_TENANCY
    ├── product/               ← PRD · IMPLEMENTATION_ROADMAP
    ├── engineering/           ← SECURITY · API_SPECIFICATION · DEPLOYMENT · INTEGRATIONS
    ├── domain/                ← PAYROLL_ENGINE · HR_WORKFLOWS · UI_DESIGN_SYSTEM
    ├── reports/               ← INTEGRATION_REPORT (Wave B) · WAVE_D/E (impl + schema) · WAVE_F (first boot) · WAVE_G (startup blockers) · MIGRATION (TS→Java mapping)
    ├── modules/               ← 20 per-module port specs (docs/modules/<module>.md)
    └── superpowers/           ← specs/ (design) · plans/ (implementation plans)
```

## Rules (enterprise conventions)

1. **Frontend = sirf UI.** `frontend/src` me backend code (services/repositories/api/infrastructure) kabhi nahi aayega.
2. **Backend = modular monolith.** Har module apne `api/application/domain/infrastructure` layers ke andar; dusre business module ko import karna ArchUnit test fail karta hai. Sirf foundation (`common`, `modules.auth`, `platform.*`) shared hai.
3. **Deploy alag.** Docker/Caddy sirf `deploy/` me; app code ke saath config nahi ghulega.
4. **Docs grouped.** Naya doc sahi folder me jayega (architecture/product/engineering/domain/reports/modules); tracker hamesha `docs/TASKS.md`.
5. **Secrets kabhi repo me nahi.** Sirf `.env.example` placeholders; asal values environment se.

## Renesting (DONE 2026-12-09, Wave D integration)

Backend packages enterprise layout me hain — `com.workzenhr.modules.<module>` (20 modules)
aur `com.workzenhr.platform.{tenant,infrastructure,worker}`. Mechanical rename script se hua
(1106 files), ArchUnit test update hua, aur full `mvn test` **677 tests BUILD SUCCESS** se verify hua.
Baad me kisi module ko microservice banane par sirf uska `modules/<name>/` folder uthana hai.
