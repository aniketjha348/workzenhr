# WorkZenHR Documentation

Everything in this directory describes the code in `apps/` and `infra/` as it exists today. When a document and the code disagree, the code wins — please fix the document.

| Document | Read it when you need… |
|---|---|
| [PRD.md](PRD.md) | Product scope, personas, modules, pricing model, success metrics |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Runtime topology, routing/surface model, auth flow, payroll engine, queues, deployment |
| [DATABASE_DESIGN.md](DATABASE_DESIGN.md) | The 37 Prisma models, tenancy keys, dual SQLite/PostgreSQL schemas, migrations |
| [API_SPECIFICATION.md](API_SPECIFICATION.md) | Every `/api/v1` endpoint — auth, permissions, request/response, errors |
| [MULTI_TENANCY.md](MULTI_TENANCY.md) | Host resolution, provisioning, subscription lifecycle, the five isolation layers |
| [SECURITY.md](SECURITY.md) | Threat model, authentication factors, CSRF, rate limiting, secrets, headers |
| [POSTGRES_RLS.md](POSTGRES_RLS.md) | Why production needs two database roles, and how to verify a deployment |
| [COMPLIANCE.md](COMPLIANCE.md) | EPF/ESI/PT/TDS/Gratuity/LWF matrix and the per-financial-year review checklist |
| [IMPLICIT_CONTRACTS.md](IMPLICIT_CONTRACTS.md) | Load-bearing invariants (50 of them) and the tests that enforce each |
| [IMPLEMENTATION_ROADMAP.md](IMPLEMENTATION_ROADMAP.md) | What shipped, what is left, and the order to do it in |
| [TASKS.md](TASKS.md) | Archive index for the historical build logs |
| [LINE_LIMIT_POLICY.md](LINE_LIMIT_POLICY.md) | The 250-line-per-file rule, its exceptions, and current measurements |
| [UI_DESIGN_SYSTEM.md](UI_DESIGN_SYSTEM.md) | Component inventory, layout shell, patterns for new screens |
| [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md) | Tokens, typography, shape/elevation, status semantics |
| [DESIGN_AUDIT.md](DESIGN_AUDIT.md) | The audit snapshot that drove the design passes (historical) |
| [DESIGN_IMPROVEMENTS.md](DESIGN_IMPROVEMENTS.md) | The ranked improvement plan and its completion status |
| [ICLOUDEMS_ARCHITECTURE_ANALYSIS.md](ICLOUDEMS_ARCHITECTURE_ANALYSIS.md) | Reference analysis of the multi-tenant/OTP patterns this product follows |

## Historical build logs

`doc/tasks/` records the implementation waves in the order they happened. They are useful as design rationale and useless as a description of the current code — read the documents above first.

| File | Covered |
|---|---|
| [tasks/01-foundation.md](tasks/01-foundation.md) | Schema, auth, RBAC, payroll engine, API skeleton |
| [tasks/02-design-passes.md](tasks/02-design-passes.md) | Design system passes 1–10 |
| [tasks/03-reference-replica.md](tasks/03-reference-replica.md) | Replicating the reference HRMS surface-by-surface |
| [tasks/04-nov2026-upgrade.md](tasks/04-nov2026-upgrade.md) | Nov 2026 hardening: queues, RLS, OTP, billing, compliance refresh |

## Reading order for a new engineer

1. [ARCHITECTURE.md](ARCHITECTURE.md) — get the shape of the system.
2. [MULTI_TENANCY.md](MULTI_TENANCY.md) — understand why every query carries a `tenantId`.
3. [DATABASE_DESIGN.md](DATABASE_DESIGN.md) — then open `apps/web/prisma/schema.prisma` next to it.
4. [API_SPECIFICATION.md](API_SPECIFICATION.md) — then read `apps/web/src/lib/server/api.ts`.
5. [SECURITY.md](SECURITY.md) and [IMPLICIT_CONTRACTS.md](IMPLICIT_CONTRACTS.md) — the rules that will bite you.
6. [COMPLIANCE.md](COMPLIANCE.md) before touching anything under `src/lib/payroll-engine/`.

## Conventions used here

- Paths are repository-relative (`apps/web/src/...`), not absolute.
- "Tenant" is the customer organisation; "platform" is the SaaS operator plane.
- Money is stored as integer **paise** at rest in payment tables and integer **rupees** in payroll amounts; the document that covers the table says which.
- Endpoint lists name the file path, so a rename is easy to spot.
- `doc/tool-results/` is scratch output from audit runs (screenshots, raw command dumps), not documentation. Nothing links to it and it can be cleared at any time.

## Instructions for coding agents

`AGENTS.md` at the repository root carries repo-wide rules and the command table;
`apps/web/AGENTS.md` adds the schema, API and component conventions for the web app.
Both point back here rather than duplicating these documents.

## Keeping these documents honest

Several documents carry claims that a test enforces: model/field parity between the two Prisma schemas, presence of every `tenantId` model in `TENANT_OWNED_MODELS`, absence of `JSON.parse` in routes, the permission→module map, and pricing arithmetic. `apps/web/tests/implicit-contracts.test.ts` is the fastest way to find out that a code change invalidated a document.
