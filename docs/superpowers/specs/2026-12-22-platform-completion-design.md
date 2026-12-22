# Platform Completion & Broken-Flow Remediation — Design

Date: 2026-12-22
Status: Draft for approval
Owner: Aniket (product) · implemented by agent teams

## Intent and why

WorkZen HR's tenant modules are largely built, but three audits (platform
console, broken logic flows, money & mail) found that the product is not
yet production-complete around its edges:

- A brand-new owner can sign up, pay nothing, receive no verification
  email (SES sandbox / unconfigured mail), and still be hard-locked out of
  the workspace they just created. There is no self-serve escape.
- The platform console has working pages, but several P1 dead ends: a
  payment "Retry" that can never succeed, and tenant-detail actions whose
  backend endpoints exist but have no UI (custom domain + verify, admin
  password reset, profile edit).
- Paid plans are advertised, but there is no tenant-facing billing or
  checkout. Razorpay is not configured in production, signup always lands
  on the free plan, and a paid plan can be provisioned without payment.
- Some workflows are advertised but cannot run (WFH / employee-profile
  approval chains fail on a DB CHECK), and payroll's attendance feed is
  fail-open by default contrary to its own documentation.

The goal is a platform that is complete and honest end to end: every
button can succeed, every advertised flow can run, new users are never
trapped, and money can actually change hands.

## Goals

1. **Phase 0 (unblock):** new-owner signup never dead-ends on undeliverable
   mail; payroll fails closed on attendance-feed errors; WFH and
   EMPLOYEE_PROFILE approval chains work; mail failures are visible.
2. **Phase 1 (console):** the platform console becomes the primary
   operator surface. Anything the owner routinely manages (tenants,
   billing, plans, mail health, monitoring, settings) must be doable
   there; no dead buttons and no saved-but-inert settings.
3. **Phase 2 (money):** Razorpay configured; tenant Billing page with
   plan/seat changes and verified checkout; free-plan continuity; trial end
   and dunning automated; paid signup impossible without payment.
4. **Phase 3 (hardening):** mail outbox/retry and invitations; WFH
   attendance effect; remaining advertised-but-inert features either wired
   or honestly removed; monitoring and settings made real.

## Non-goals

- New big modules (LMS, workflow engine, custom-fields forms builder) and
  vendor integrations already documented as out of scope.
- Redesigning the UI language; this is functional completion on the
  existing ERP-style design system.
- FVU-validated statutory return files, bank payment file formats, and
  other payroll filing depth items beyond what already exists.
- Marketing-site redesign.

## Anti-goals (this would be a failure even if it "works")

- Shipping buttons that silently do nothing, or settings that save but have
  no consumer.
- Letting an unverified owner in *permanently* by deleting the security
  gate, instead of making the gate conditional on provable delivery.
- Giving paid features away because a payment path was left unwired.
- Hiding mail failures from the person waiting for the mail.

## Constraints

- Keep existing routes, APIs and behaviour unless a change is explicitly
  part of a fix; keep pinned tests green (`frontend/e2e/*`, `frontend/tests`,
  backend suites).
- Repo rules: `cd frontend && npx tsc --noEmit`, `npx eslint .`, `bun test`
  must pass before every push; no attribution trailers; migrations are
  additive and follow the existing RLS conventions.
- App-module styling guardrail: `rounded-lg`/`shadow-xs` only; semantic
  status tokens instead of raw palette colours.
- Secrets (Razorpay keys, SMTP password) only via environment /
  Secrets Manager; nothing committed.
- SES production access is an external AWS review; the design must degrade
  gracefully while it is pending.
- Razorpay key ID/secret must be supplied by the owner (dashboard).

## Approaches considered

### A. Verification gate while mail can fail

1. **Remove the hard gate permanently.** Simple, but drops the ownership
   check the gate exists for.
2. **Keep the gate as-is; only fix SES.** Correct once SES leaves
   sandbox, but new users stay trapped whenever delivery fails (sandbox,
   outage, quota).
3. **Gate conditional on proven delivery (chosen).** Persist the delivery
   outcome of the verification mail; the server hard-gates only when a
   verification mail was actually delivered. When delivery failed, the
   workspace is usable with an honest "verify your email" banner, and the
   verify page shows the real failure instead of a fake success.
   Trade-off: during a mail outage, an owner with a mistyped/victim email
   can use their workspace unverified. Accepted: the owner chose the
   password at signup, and the gate returns as soon as delivery works.

### B. Where paid plans are purchased

1. **Checkout inside signup.** More immediate, but two payment surfaces,
   complex provisioning ordering, and the existing product decision
   (#107) moved plan choice out of signup.
2. **Free signup + tenant Billing page (chosen).** Signup is always the
   free plan (enforced server-side, not just in the form); upgrades, seat
   changes and invoices live in one tenant-scoped Billing surface with
   Razorpay Checkout and verified payment before entitlements change.
   Trade-off: an extra page to build, but one payment path to secure.

### C. How the work is executed

1. **One agent at a time.** Simple, but slow for ~4 phases.
2. **Parallel agent teams per phase with file ownership (chosen).**
   Independent workstreams run as subagents; shared files (migrations,
   `application.yml`, tokens) are owned by one stream at a time and merged
   in a fixed order. Each phase ends with the full verification gate.

## Design

### Phase 0 — Unblock

- **Verification delivery outcome.** New additive column on `tenant_user`
  (e.g. `email_verification_delivered boolean not null default false`),
  set true only when `MailPort` reports `sent`. `resendVerification`
  updates it. `ServerIdentityBoundaryFilter` rejects unverified users only
  when delivered is true; otherwise tenant APIs stay open and the shell
  shows a non-blocking verify banner. Signup response carries
  `emailSent`/delivery so the UI says the truth ("email nahi ja saka, par
  workspace ready hai").
- **Payroll LOP feed.** Flip `WORKZENHR_PAYROLL_ATTENDANCE_FAIL_CLOSED`
  default to true so a failed attendance feed is a loud 400 instead of a
  silent zero-LOP full-salary run; keep the env override documented.
- **Approval modules.** New migration widens the `approval_workflow.module`
  / `approval_step.module` CHECKs to include `WFH` and `EMPLOYEE_PROFILE`,
  plus a persistence test that saves and starts such a chain.
- **Mail observability.** CloudWatch alarm on the backend's
  `Mail send failed` log pattern (ops), and honest UI on signup/resend.
  Password-reset stays neutral (no account enumeration) but logs/alert.

### Phase 1 — Platform console as the control room

Principle: if the owner needs it to run the business, it should be
manageable from `/admin/*` (except customer-facing self-serve billing and
secrets that must stay in the deployment environment).

- Tenant detail gains UI for endpoints that already exist: profile edit
  (`PATCH /tenants/{id}`), custom domain + verify-domain, and
  reset-tenant-admin-password. Suspend reason and audit date filter if
  cheap.
- Billing console: payment "Retry" creates a fresh renewal order (never a
  guaranteed 503); manual/comped plan assignment is possible but labelled
  as such; subscription actions role-gated (OPERATIONS), plans
  (SUPER_ADMIN).
- Access & roles: edit dialogs for access bundles, role templates and
  global holidays (PUT endpoints exist).
- Mail health: console shows the effective mail configuration status
  (enabled/from/domain, never the SMTP password), a "send test email"
  action, and recent delivery failures from the logs/metrics. SMTP
  credentials remain deployment-managed.
- Settings honesty: email settings are labelled deployment-managed (mail
  reads env, not the settings table); notification toggles either get a
  consumer or are removed.
- Monitoring gains queue/worker depth from the existing job tables.
- Users/sessions: active sessions list and revoke where the backend
  already supports it; otherwise listed as a documented gap.

### Phase 2 — Money

- **Configuration:** Razorpay key ID/secret/webhook secret in Secrets
  Manager, referenced by the ECS task; webhook URL registered for
  `payment.captured`, `order.paid`, `payment.failed`.
- **Server restriction:** public signup accepts only the free plan.
- **Tenant Billing page (`/app/billing`)** with tenant-scoped endpoints:
  current plan, seats/usage, plan catalog with live quotes, invoices and
  receipts, upgrade/downgrade, cancel.
  - Upgrade: create server-priced order → hosted gateway handoff (no CSP
    loosening) → server verifies signature and amount → plan/seats applied
    → invoice settled.
  - Downgrade: scheduled at period end; blocked while the tenant exceeds
    the target plan's seat/employee cap.
  - Accessible even when the subscription has expired (billing paths are
    exempt from the subscription-access denial so recovery is self-serve).
  - Mutation is OWNER-only in v1 (invoices are exposed on this page).
- **Lifecycle automation:** scheduled job that expires trials, applies
  grace/PAST_DUE, keeps Starter on a perpetual free period, and queues
  reminder mails (trial ending, payment failed, plan expired). No
  auto-charge mandates in this scope: renewal is customer-initiated
  (reminder + pay), monthly or annual per the customer's choice.
- **Billing correctness:** plan/seat changes create priced invoices
  (upgrade prorated, downgrade next cycle); renewal/retry settle once.

### Phase 3 — Hardening

- Mail: persistent outbox with retry/backoff, invitation mail for
  operator-created owners and preboarding links, bounce/complaint handling
  via SES/SNS.
- WFH approvals write an attendance/WFH status and are excluded from LOP
  (or WFH is documented as non-pay-affecting in the UI).
- Expense "include in payroll" flag is consumed by payroll or removed.
- HR_EXECUTIVE maps to explicit permissions instead of EMPLOYEE.
- Session/device management, scheduled report email delivery, helpdesk SLA
  timers only if time allows; otherwise they stay documented-open.

## Decisions made here (check these while reading)

- Gate is conditional on proven delivery (A3), not removed (A1) and not
  kept blind (A2).
- Signup stays free-plan-only; paid purchase happens in tenant Billing
  (B2).
- Parallel agent teams per phase with single-owner shared files (C2).
- Razorpay keys come from the owner; the design never stores them in the
  repo.
- Mail failure visibility is part of Phase 0, not a later polish item.

## Builder-check resolutions

These settle the questions raised by the design review. Items marked
"my call" are the author's decisions, open to correction.

1. **Checkout vs strict CSP (my call):** v1 does not loosen the Content
   Security Policy. Billing uses a server-priced order plus a hosted
   gateway handoff and webhook/confirm settlement; embedded Checkout is a
   later enhancement.
2. **Recurring charge:** no mandates/auto-charge in this scope. Customer
   chooses monthly or annual; reminders are sent each cycle and the
   customer pays. Razorpay Subscriptions can come later.
3. **Existing paid tenants (my call):** they are test workspaces, so they
   are grandfathered as-is (no dunning migration, no back-charge). The
   operator console may still assign plans manually for sales-assisted
   cases; such assignments are recorded as manual/comped, never as paid
   invoices.
4. **Verification-delivered flag (my call):** monotonic "ever delivered"
   (a later failed resend never re-locks the gate). Existing unverified
   accounts are backfilled to false so nobody stays trapped on deploy;
   the gate re-arms after the next successful delivery.
5. **Billing while locked out (my call):** `/api/v1/tenant/billing/**`
   (and the page bootstrap) are exempt from the subscription-access
   denial. Authentication, tenant binding and the verification rules
   still apply.
6. **Trial / free state machine (my call):** Starter is a perpetual free
   plan (ACTIVE, no trial period). Paid plans may start as TRIAL: at
   `trialEndsAt` the subscription becomes PAST_DUE and dunning mails
   start; after the grace window it downgrades to Starter (never a full
   lockout). Cancel takes effect at period end and ends on Starter.
7. **Tenant billing authorization:** OWNER-only for view and mutation in
   v1. The controller guard is a dedicated `billing:manage` permission
   that OWNER holds via `*`, so other roles can be granted it later
   without code changes.
8. **Downgrade over limits (my call):** blocked while the tenant exceeds
   the target plan's `maxSeats`/employee cap; nothing is deleted and
   modules outside the target plan simply stay hidden through the
   existing entitlement rules.
9. **Delivered flag vs outbox (my call):** verification mail stays
   synchronous in Phase 0. If the Phase 3 outbox lands, the flag is set
   only after the worker's transport attempt succeeds, never on enqueue;
   bounces never set it.
10. **WFH payroll treatment (my call):** an approved WFH day is recorded
    as a present-day attendance marker and is excluded from LOP.
11. **HR_EXECUTIVE (my call):** maps to an explicit permission set
    equivalent to HR_MANAGER plus `reports:read` and `payroll:read`, with
    no payroll approval and no `settings:manage`. Final list is pinned in
    the plan.

### Plan caps (answer to "user cap kitna rakhna chahiye?")

The cap comes from the live plan catalog, not the UI: Starter free
(10 employees max), Professional (25 included, 100 max), Business (100
included, 500 max), Enterprise (500 included, effectively unlimited).
Paid plans are per-seat, so the cap is `maxSeats`; the free plan's cap is
its 10-employee limit. Seats are purchased on the Billing page; the
backend already enforces seat limits on employee creation.

## What is left to the builder

- Exact migration numbers and column names; the outbox schema; the
  scheduled-job framework choice (existing scheduler pattern vs a worker);
  the precise proration rule; which Phase 3 leftovers are cut when time
  runs out; and the final split of workstreams per phase.
