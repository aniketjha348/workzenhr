# Audit Fixes Plan — 2026-12-11

Source: `docs/reports/CODEBASE_AUDIT_2026-12-11.md` (§§0–9 + executive summary).
Branch: `audit-fixes` (baseline commit `302a01f` on `main`, pre-fix snapshot).
Execution: subagent-driven, one task at a time (implementer → scoped review → fix loop
(max 2 rounds, then ruling/park) → controller commits). TDD: failing test first for
code tasks (RED evidence in task report), config tasks verified by builds.

Global constraints:
- No behavior change beyond the finding; smallest diff that fixes it.
- Run targeted tests during work; controller runs full backend suite + FE typecheck/build at milestones (after T8, T13, final).
- Never weaken existing tests to pass; update oracle tests only where the audit proved the oracle enshrines the bug (T10 PF), with derivation comments.
- No new dependencies. No schema changes except T15 (V38 indexes, forward-only; V1 frozen).
- Controller commits after review; implementers do NOT commit (Windows adaptation of SDD review-package: controller generates `git diff` files).
- Model: subagent tool forbids setting model unless user names one — inherited session model used (ruling).

## Tasks (sequential)
- T1 Deploy/config hygiene: `.dockerignore` (frontend+backend), compose loopback-bind frontend/backend ports, frontend Dockerfile lockfile-faithful + Node 22, prod profile: springdoc disabled, multipart limits (in application.yml: file 5MB/request 10MB so app caps work), LOP fail-closed required in prod, custom-fields encryption key required in prod. Verify: `docker compose config` (with dummy env) + backend test compile.
- T2 letters:manage enforcement on template mutations + letter act (controller + service defence-in-depth), tests.
- T3 Tax-profile IDOR: self-service routes bind employeeId from session only (upsert/submit/proof create+list), tests.
- T4 Platform billing role-rank: Plan/Payment/Subscription controllers via PlatformActorResolver per TS gates, tests.
- T5 Payslip/tax-profile READ scope by permission (`payroll:read_all` for workspace scope), tests.
- T6 Rate-limit client IP from `getRemoteAddr()` (native forward-headers) in Auth + Public filters, tests.
- T7 Webhook SSRF: deny private/reserved/link-local/loopback resolved IPs for https (keep http-loopback-only), testable IP-check seam, tests.
- T8 Biometric reads gating: devices/dashboard/events/checkpoints reads require `attendance:manage_devices`; root-mode serial-only push disabled in prod profile (config property, rite default documented), tests.
- T9 Payroll loans: cancel reverts recoveries; installments fetched `period <= runPeriod` oldest-first; approve rejects empty schedule. New LoanServiceImpl tests + cancel test.
- T10 Payroll statutory: PF wages capped at ceiling (no election flag exists; update oracle tests with derivations); FY24-25 `rebateMarginalRelief=false`; first-payslip TDS uses remaining-months-from-joining (wire joining date if present on profile port, else period-month index).
- T11 DTO bare-array trio: FE SalaryStructures + TaxCertificates(+ESS mine) treat bare arrays; BE PayrollRuleController returns `{current,versions}`. Tests/typecheck.
- T12 Tax-certificate import (multipart BE endpoint matching FE FormData) + download streams bytes. Tests.
- T13 DTO enrichment: PayslipResponse +name/code/period/runStatus; Loan responses +name/code + FE detail unwrap; TdsReturnResponse nested `reconciliation` (keep flat fields); run-detail `total` alias `totalPayslips`. Tests.
- T14 Test blind spots: Reports read-model tenant-isolation integration test (opt-in pattern), ArchUnit tightening (common/auth/platform.infrastructure rules, drop allowEmptyShould if green), RLS enumeration integration test.
- T15 Perf quick wins: tasks pageSize clamp ≤100; run-detail/payslip DB pagination; remove overview duplicate 14-day query if safely dedupable; V38 indexes (payslips by run/employee, structures by employee/effective, attendance by tenant+date+status).
