# Wave D Report — Impls slice 2 + Payroll P0 + Tenant Wiring + Renest

Date: 2026-12-09. Stack: Java 25 + Spring Boot 3.5.16. Method: 10 parallel agents + integrator.

## Verified results

- Pre-renest full suite: **613 tests BUILD SUCCESS**
- Post-renest full suite: **677 tests BUILD SUCCESS** (integrator run, `mvnw test`)
  (count difference = Wave D test classes compiled incrementally in baseline run timing; current authoritative run is 677)
- Backend renested: `com.workzenhr.modules.<20>` + `com.workzenhr.platform.{tenant,infrastructure,worker}` + `common`
- ArchUnit: business↔business forbidden; platform.tenant/platform.worker → modules forbidden

## Wave D delivered per agent

| Agent | Impls | Tests |
|---|---|---|
| Tenant wiring | TenantRegistryAdapter (platformadmin), TenantResolutionFilter, config, yml keys | 11 new (54 scoped incl. Wave C tenant) |
| Platformadmin | TenantService, PlatformUserService (auth repos+BCrypt), Settings, AuditLog, DemoRequest, Dashboard (repo counts only), Monitoring (real JVM+repo) | 41 |
| Billing | Plan/Subscription/Payment services, Pricing (TS pricing-core port, TS oracle tests), ModuleCatalog (21 entries), PlanConfig, SubscriptionPolicy; Razorpay+SeatEnforcement fail-closed 503/501 | 46 |
| Documents | LocalDocumentStorageService (tenant-prefixed, traversal guard), Document/LetterTemplate/LetterRequest services, serial LTR-YYYY-#### | 49 |
| Communications | Announcement (ack idempotent), Poll (TS re-vote=change semantics), Helpdesk (code alloc + state machine) | 32 |
| Recruitment | Jobs/Candidates (stage machine)/Interviews/Analytics/PublicCareers (TenantRegistryPort) | 19 |
| Lifecycle | Templates/Tasks/Exits (settle guards, preview deferred honestly — needs payroll salary base) | 32 |
| Notifications | List/read/preferences + delivery to explicit employee user; permission-holders 501 deferred | 20 |
| Expenses | Claim state machine submit/approve/reject/reimburse, guarded transitions, self-approval blocked | 25 |
| Payroll calculators P0 | 12 TS files → Java pure calculators + presets (CA-verification markers), Chap VI-A + TDS needed by core | 131 |

Impl classes total across waves A–D: ~50 service impls. Remaining contract-only modules: performance, settings, reports, payroll services (calculators ready), marketing (facade by design).

## Integrator rulings this wave

1. **ADR-004 interim:** uniform UUID string IDs (platformadmin IDENTITY→UUID fixed Wave C).
2. **ADR-003 interim:** snake_case tables (greenfield baseline decision pending Flyway wave — legacy PascalCase migration only matters if importing hrms production data, which is a separate migration project).
3. Marketing duplicate public controllers retired (owners single) — mappings 237→233.
4. Pom ownership: integrator pre-adds deps (Flyway, springdoc) before Wave E so parallel agents never edit pom.

## Honest limitations (unchanged, documented per module)

- Controllers in most modules still build actor context from `X-Tenant-Id/X-Actor-*` headers (Wave E refactors employees/leave/attendance first).
- No DB-backed run yet: no migrations, `ddl-auto: validate` (Wave E: Flyway baseline generation; Docker available for validation).
- Full provisioning transaction (tenant+billing+owner+RLS) undesigned — platformadmin create is tenant-row only.
- Payroll run service + P1/P2 calculators, performance/settings/reports impls — Wave E/F.

Next: Wave E (see docs/TASKS.md wave log).
