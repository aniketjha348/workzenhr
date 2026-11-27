# Task archive

Historical execution logs. They are kept because they record *why* decisions were
made and in what order, not because they describe the tree as it is today. Each
part opens with a banner listing what has since changed.

| Part | Covers | Period |
|---|---|---|
| [01-foundation.md](tasks/01-foundation.md) | Brand, foundation, phases 1–7 of the original build | Build start → rebrand |
| [02-design-passes.md](tasks/02-design-passes.md) | UI consistency passes across landing, auth, tenant and platform | After foundation |
| [03-reference-replica.md](tasks/03-reference-replica.md) | Landing-page hierarchy and copy refinement | Follow-up pass |
| [04-nov2026-upgrade.md](tasks/04-nov2026-upgrade.md) | Statutory payroll completeness, PostgreSQL + RLS, pricing | November 2026 |

## Where current state lives instead

| Question | Document |
|---|---|
| What is the system, and how is it structured? | [ARCHITECTURE.md](ARCHITECTURE.md) |
| What does each endpoint do? | [API_SPECIFICATION.md](API_SPECIFICATION.md) |
| What tables and columns exist? | [DATABASE_DESIGN.md](DATABASE_DESIGN.md) |
| What is shipped and what remains? | [IMPLEMENTATION_ROADMAP.md](IMPLEMENTATION_ROADMAP.md) |
| What are the product requirements? | [PRD.md](PRD.md) |
| What are the security controls and gaps? | [SECURITY.md](SECURITY.md) |
| What do the statutory rules say? | [COMPLIANCE.md](COMPLIANCE.md) |
| What is the design contract? | [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md), [UI_DESIGN_SYSTEM.md](UI_DESIGN_SYSTEM.md) |

## Known stale details in the archive

These appear in the logs below and are wrong today. They are left in place so the
record is not rewritten, and listed here so nobody quotes them:

| Stale claim | Current fact |
|---|---|
| `30 models` | 37 models in each schema |
| `workzenhr.io` / `acme.workzenhr.io` | `workzenhr.in` / `acme.workzenhr.in` |
| Pushed to SQLite `db/custom.db` | PostgreSQL in production, 11 migrations, RLS enabled; SQLite remains for dev/test |
| `src/lib/payroll-engine.ts` | `src/lib/payroll-engine/` module folder |
| Hash routing (`#/app`, `#/admin`) | 16 real App Router pages + host-based routing (`src/proxy.ts`); hashes only for legacy links |
| "Tests and CI not written by policy" | 30 test files, `.github/workflows/ci.yml` and `deploy.yml` |
| Maharashtra PT ₹7,999 / ₹12,000 bands | ₹7,500 / ₹10,000 bands (₹0 / ₹175 / ₹200, ₹300 in February) |
| `14-day trial` on paid plans | No trial: `TRIAL_DAYS = 0`, Starter free up to 10 employees |
