# WorkZenHR — Directory Tree

Last verified: 2026-12-17 against `main`. The tree below lists the directories
that matter; generated/ignored trees (`.next/`, `node_modules/`, `target/`,
`artifacts/`, `.superpowers/`, `.agents/`) are omitted.

```
workzenhr/
│
├── README.md                  ← project overview, how to run
├── DIRECTORY_TREE.md          ← this file (map of the repo)
├── CHANGELOG.md               ← release history (releases are tagged by the deploy workflow)
├── LICENSE                    ← proprietary (all rights reserved; owner may relicense)
├── .env.example               ← placeholders only ([CONSUMED]/[PLANNED])
├── .gitignore
├── .github/
│   └── workflows/             ← ci.yml (tests) · deploy.yml (ECS) · security.yml (weekly scans)
│
├── frontend/                  ← Next.js 16 + React 19 + Tailwind 4 (the whole UI)
│   ├── Dockerfile
│   ├── package.json / bun.lock
│   ├── next.config.ts / tsconfig.json / postcss / eslint / components.json
│   ├── public/
│   ├── docs/                  ← ENTERPRISE_UI_REFERENCE (design + deferred-work record)
│   ├── tests/                 ← bun test suites (components, hooks, module characterization)
│   └── src/
│       ├── app/               ← the single app route (/), /spa shell, marketing + legal pages
│       ├── components/        ← ui/ (primitives) · shared/ · layout/ (router, AppRoot) · dashboard/
│       ├── config/            ← app.ts (identity + canonical site URL)
│       ├── hooks/
│       ├── lib/               ← ai/, widgets/ (registry + role layouts), theming, export
│       ├── shared/            ← constants · permissions · types · utils · tenant (host topology) · middleware (API client)
│       ├── styles/
│       └── modules/           ← 20 feature modules (ui/ + services/ + types)
│           ├── auth/ui/ · employees/ui/ · payroll/ui/ · attendance/ui/ · leave/ui/
│           ├── approvals/ui/ · assets/ui/ · billing/ui/ · communications/ui/ · documents/ui/
│           ├── expenses/ui/ · lifecycle/ui/ · marketing/ui/ · notifications/ui/ ·
│           ├── performance/ui/ · platform-admin/ui/ · recruitment/ui/ · reports/ui/
│           └── settings/ui/ · tenant-workspace/ui/ (shell, account, command palette)
│
├── backend/                   ← Java 25 + Spring Boot 3.5.16, modular monolith
│   ├── pom.xml · mvnw / mvnw.cmd · .mvn/wrapper/ · Dockerfile
│   └── src/
│       ├── main/java/com/workzenhr/
│       │   ├── WorkzenhrApplication.java
│       │   ├── common/        ← shared kernel: ApiResponse, error codes, handler
│       │   ├── modules/       ← 20 business modules, each self-contained:
│       │   │                    api/ → application/ → domain/ → infrastructure/
│       │   │   ├── auth/      ← FOUNDATION: login/session/identity (BCrypt, DB sessions,
│       │   │   │                MFA/TOTP, password reset, per-user preferences)
│       │   │   ├── employees/ payroll/ attendance/ leave/ recruitment/
│       │   │   ├── approvals/ assets/ billing/ communications/ documents/
│       │   │   ├── expenses/ lifecycle/ marketing/ notifications/ performance/
│       │   │   └── platformadmin/ reports/ settings/ tenantworkspace/
│       │   └── platform/      ← FOUNDATION packages
│       │       ├── tenant/    ← hostname → tenant resolution, context, filters, ports
│       │       ├── infrastructure/ ← mail (SMTP + log-only), web adapters
│       │       └── worker/    ← background jobs (daily-ops)
│       ├── main/resources/
│       │   ├── application.yml / application-prod.yml   ← prod has no silent secret defaults
│       │   └── db/migration/   ← Flyway V1..V50
│       └── test/java/com/workzenhr/
│           ├── architecture/  ← ModularArchitectureTest (boundary guard)
│           ├── integration/ · security/   ← Postgres-backed flow/isolation suites
│           └── <module>/      ← unit tests per module
│
├── infra/                     ← runtime + cloud infrastructure
│   ├── docker/                ← docker-compose.yml (frontend+backend+postgres+redis+caddy) · Caddyfile
│   ├── ecs/                   ← task-definition snapshots (reference; AWS is authoritative) + refresh script
│   ├── iam/                   ← github-deploy-policy.json
│   └── terraform/             ← placeholder until resources are codified
│
├── deploy/
│   └── deploy-ecs.sh          ← THE production deploy (CI calls it; manual runs use it too)
│
├── tools/
│   └── biometric-connector/    ← on-prem punch bridge (python) + installers
│
└── docs/                      ← grouped documentation
    ├── MASTER_PROMPT.md       ← reusable master prompt for new agent sessions
    ├── architecture/          ← ARCHITECTURE · BACKEND_ARCHITECTURE · DATABASE_DESIGN · MULTI_TENANCY
    ├── product/               ← PRD · IMPLEMENTATION_ROADMAP
    ├── engineering/           ← SECURITY · API_SPECIFICATION · DEPLOYMENT · INTEGRATIONS
    ├── domain/                ← PAYROLL_ENGINE · HR_WORKFLOWS · UI_DESIGN_SYSTEM
    ├── modules/               ← per-module port specs (docs/modules/<module>.md)
    ├── reports/               · ux-flow/ · ux-paths/ · biometric/
    └── superpowers/           ← specs/ (design) · plans/ (implementation plans) · sdd/
```

## Rules (enterprise conventions)

1. **Frontend = UI only.** No backend code (services/repositories/api/infrastructure) under `frontend/src`.
2. **Backend = modular monolith.** Each module stays inside its own
   `api/application/domain/infrastructure` layers; importing another business
   module fails the ArchUnit test. Only foundation (`common`, `modules.auth`,
   `platform.*`) is shared.
3. **Deployment is separate.** Infra config lives in `infra/`; deploy entrypoints in `deploy/`.
4. **Docs are grouped.** New docs go to the right folder; `docs/TASKS.md` tracks status.
5. **Secrets never enter the repo.** Only `.env.example` placeholders; real values come from the environment.

To split a module into its own microservice later, lift just its
`modules/<name>/` folder.
