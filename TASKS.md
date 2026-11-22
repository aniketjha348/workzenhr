# TASKS.md — WorkZenHR Multi-Tenant HRMS SaaS

Execution log mapped to the 7-phase roadmap. All items marked **[done]** were implemented,
run through `bun run lint` (clean), and verified end-to-end in a real browser
(see IMPLEMENTATION_ROADMAP.md for the acceptance criteria table).

## Brand & Design QA pass (latest session)

- [done] Full rebrand Meridian HR → **WorkZenHR**: ensō+W LogoMark / two-tone wordmark (`logo.tsx`),
  favicon (`public/logo.svg`), page metadata + JSON-LD, marketing copy, auth and platform surfaces
- [done] Database re-seeded under the new identity: `admin@workzenhr.io` (SuperAdmin@123),
  `support@…`, `finance@…`; global settings `brandName: WorkZenHR`, `rootDomain: workzenhr.io`
- [done] Landing-page deep audit (design-director review, VLM-assisted visual QA) with fixes:
  solution cards get distinct semantic icons (was 4× identical); footer/sidebar group headers
  raised stone-400 → stone-500 (WCAG AA contrast); hero dashboard mock recolored to strict
  emerald+stone single-accent discipline (was violet/amber); dark-CTA secondary button contrast
  bumped; mobile menu made session-aware ("Open workspace" when authenticated, matching desktop);
  shared `PageHeader` h1 `truncate` → `text-balance` (long org names no longer clipped on mobile)

## Phase 1 — Foundation **[done]**

- [done] Repository inspection, dependency + convention audit
- [done] `PRD.md`, `ARCHITECTURE.md`, `DATABASE_DESIGN.md`, `API_SPECIFICATION.md`, `SECURITY.md`, `MULTI_TENANCY.md`, `UI_DESIGN_SYSTEM.md`, `IMPLEMENTATION_ROADMAP.md`
- [done] Prisma schema: 30 models, tenant-scoped, composite uniques/indexes, soft deletes — pushed to SQLite (`db/custom.db`)
- [done] Auth: scrypt password hashing (node:crypto), DB-backed sessions, httpOnly SameSite cookies, separate PlatformUser/TenantUser identities, brute-force rate limiting
- [done] Tenant resolution: server-side session→tenant binding; client-supplied tenant identifiers validated (`assertTenantMatch`), never trusted
- [done] Transactional, idempotent tenant provisioning (slug validation, reserved slugs, defaults seeding: leave types, shifts, statutory rules, welcome announcement)
- [done] Marketing site: 12 sections, premium minimalist design, sticky footer, responsive, SEO metadata, real CTA routes
- [done] Signup flow with live subdomain availability check + auto-login; login with platform/tenant separation

## Phase 2 — Platform Administration **[done]**

- [done] Platform dashboard: org counts, employees, MRR/ARR (computed from live subscriptions), growth + revenue charts, plan distribution, activity feed
- [done] Organization management: list/search/filter, create+provision, detail (usage, users, payments, activity), activate / suspend / restore / soft-delete, workspace-session termination on suspend/delete
- [done] Secure admin access reset (temp password, one-time display, sessions revoked, audit logged)
- [done] Subscriptions & billing: assign/change plans, trial extension, renewal, cancellation, reactivation, PAST_DUE handling
- [done] Payments: invoice history, failed-payment tracking, provider-agnostic manual recording (Razorpay configurable), subscription settlement on payment
- [done] Plan management: create/edit/deactivate with subscriber counts and seat-limit validation
- [done] Platform users (Super Admin/Support/Finance) with role changes, self-suspension guard, last-super-admin guard
- [done] Global settings (branding, email, notification, feature flags, maintenance mode) + Monitoring (health, services, sessions, 24h metrics) + platform audit logs

## Phase 3 — Core HRMS **[done]**

- [done] RBAC: 8 roles, 26 granular permissions, API-layer enforcement, role-filtered navigation
- [done] Employee management: tenant-prefixed code generation, CRUD, emergency contacts, history log, soft-delete (exit) with report reassignment guard, ESS-link suspension
- [done] Employee detail: profile, attendance stats, leave, salary (restricted), performance, history tabs
- [done] CSV export (directory) + CSV import (validation, duplicates, per-row errors, transactional createMany)
- [done] Organization structure: departments (head, counts), designations (levels), shifts, holidays, org chart (reporting hierarchy), workspace users (invite with temp password, role changes, suspend/reset, last-owner guard), org settings
- [done] Organization dashboard: today's attendance, pending approvals, birthdays/anniversaries, dept chart, recruitment stage stats, payroll status, holidays, activity

## Phase 4 — Workforce Management **[done]**

- [done] Attendance: daily sheet with inline marking + pending-change commit bar, range reports per employee, late/overtime computation, holiday awareness, correction support
- [done] ESS check-in/check-out with grace-period lateness, break deduction, overtime detection
- [done] Leave: types (paid/unpaid), annual balances, calendar-day counting (weekends excluded), balance validation, apply (self or HR on behalf), approve/reject with balance consumption + attendance LEAVE marking + notifications, cancel
- [done] Holiday calendar (public/optional/company)

## Phase 5 — Payroll **[done]** (compliance review required before production)

- [done] Rule-driven engine (`src/lib/payroll-engine.ts`): EPF (wage ceiling), ESIC (gross ceiling), Professional Tax (state slabs), TDS (regime slabs + standard deduction) — zero hardcoded rates
- [done] Versioned PayrollRule API: new version deactivates prior, effective-dated, audit logged
- [done] Salary structures: basic/HRA %, fixed allowances, custom components, validation, deactivation on revision
- [done] Payroll runs: create→process (per-employee payslip computation)→approve (Owner/HR Admin only)→paid (publishes to ESS), cancel; separation of duties enforced
- [done] Payslips: full earnings/deductions lines, statutory breakup detail, printable view, employee self-service access restricted to own payslips
- [done] Payroll visibility gates: EMPLOYEE locked out of org-wide runs/structures/rules; dashboard payroll stats hidden from non-payroll roles

## Phase 6 — Advanced HRMS **[done]**

- [done] Recruitment ATS: job openings (dept, salary range, status), candidates (dedupe, sources), applications, kanban pipeline with stage moves, interview scheduling (interviewer, mode), feedback + ratings that update application stage data
- [done] Performance: review cycles (self/manager/overall ratings, strengths/improvements, complete), goals (progress slider, status, employee self-update scoping)
- [done] ESS dashboard: greeting, punch card, 30-day attendance stats, balances, requests, payslips, announcements, holidays, goals
- [done] Announcements: org/department audience, priorities, notification fan-out
- [done] Documents: multipart upload to tenant storage dir, permission-checked streaming download, access levels, expiry warnings, categories, employee linkage
- [done] Notifications: per-user inbox, unread badge, mark-all-read; Reports: headcount/attendance/leave/payroll/attrition/recruitment with charts

## Phase 7 — Production Readiness **[partially done — sandbox scope]**

- [done] `bun run lint` clean (0 errors, 0 warnings)
- [done] Browser E2E verification of all golden paths (see below)
- [done] Security smoke tests executed and passing (cross-tenant 404, spoof 403, employee payroll 403, ESS 200, unauthenticated 401)
- [done] Documentation bundle (8 files) + this task log
- [todo] Automated test suites (unit/integration/E2E) — not written in this sandbox by policy; test plan + cases documented in SECURITY.md
- [todo] PostgreSQL migration + RLS policies, Redis/BullMQ job workers, S3 storage, live SMTP, Razorpay keys, wildcard DNS/TLS deployment, Docker/CI-CD — production steps documented in ARCHITECTURE.md
- [todo] MFA, dark mode, biometric/GPS attendance adapters

## Verification log (Agent Browser, this deployment)

| Flow | Result |
| --- | --- |
| Marketing site render + responsive (desktop/mobile) | pass |
| Signup → workspace provisioned → auto-login → ESS-capable owner session | pass |
| Duplicate slug + reserved slug rejection | pass |
| Acme HR Admin login → dashboard (charts, approvals, birthdays, pipeline stats) | pass |
| Leave approve → balance consumed, status updated, notification sent | pass |
| Payroll run approve (separation of duties) | pass |
| Employee login → ESS dashboard → check-in (late detection) | pass |
| Owner login → ATS pipeline (all 6 stages) → job openings | pass |
| Platform admin → dashboard (MRR/growth/revenue) → tenant detail → activate | pass |
| Cross-tenant access (acme id via technova session) | 404 |
| Slug spoof `?tenantSlug=acme` + header spoof | 403 |
| Employee → org payroll runs | 403 |
| Unauthenticated tenant API | 401 |

## Rebrand verification log (Agent Browser + VLM visual QA, this deployment)

| Flow | Result |
| --- | --- |
| Landing renders WorkZenHR logo/wordmark, title, JSON-LD, 12 sections, a11y tree headings | pass |
| FAQ accordion expand; nav smooth-scroll to #pricing with scroll-mt offset | pass |
| Platform login `admin@workzenhr.io` → #/admin dashboard (charts, activity), header "WorkZenHR Platform · admin.workzenhr.io" | pass |
| Tenant login `owner@acme.com` → #/app, header "Acme Industries Pvt. Ltd. · acme.workzenhr.io", live stats (15 employees, 91% attendance 14d) | pass |
| Mobile 390px: no horizontal overflow; menu opens, session-aware CTA, navigates to #/app | pass |
| Sticky-footer architecture (min-h-screen flex-col + mt-auto) + safe-area inset | pass |
| `bun run lint` after all edits; dev.log clean (all API 200, tenant-scoped Prisma queries) | pass |
| VLM design QA of full landing capture — hero mock single-accent discipline, hierarchy, dark CTA, footer | pass |
