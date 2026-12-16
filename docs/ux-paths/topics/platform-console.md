# Topic: Platform console

Surface: `admin.host` → `/admin/login` → `PlatformApp` with routes dashboard, tenants, subscriptions, billing, plans, users, audit-logs, monitoring, settings.

## STORY-001: Platform operator checks platform health

**Type**: short
**Topic**: platform-console
**Persona**: Dev, platform support, morning check.
**Goal**: Tenant counts, queue depth, worker status, recent events.
**Preconditions**: Platform session on the admin host.
**Ideal path**: 2 — login, dashboard.
**Alternate paths**: Monitoring page shows the same infra data with more raw detail.

### Steps
1. Sign in on the admin host -> console dashboard.
2. Read tenant counts by state, employee totals, plan distribution.
3. Open Monitoring -> job queue depths (pending/processing/dead), last worker run, error rates.

### Edge Cases
- MRR/ARR is not derived from real billing snapshots (spec forbids fabricated revenue); verify the dashboard shows only what `Payment` rows support.
- Queue dead-letter growth: visible, but there is no replay button in the UI (replay is code-level).

---

## STORY-002: Operator creates a tenant for a sales-close

**Type**: medium
**Topic**: platform-console
**Persona**: Dev onboarding "Acme Industries Pvt. Ltd." after a signed deal.
**Goal**: Tenant with slug, owner, plan, trial; owner can log in.
**Preconditions**: Platform user with tenant management rights.
**Ideal path**: 4 — Tenants, create, owner + plan + slug, save, owner gets temp credentials.
**Alternate paths**: Self-serve signup on the marketing site does the same without an operator.

### Steps
1. `/admin/tenants` -> create tenant (name, slug, owner name/email, plan, trial days).
2. Save -> tenant row ACTIVE; slug reserved uniquely.
3. Owner user minted with a temporary password and must-change flag.
4. Operator hands the temp password out-of-band; owner signs in and is forced to set a password.

### Variations
- Re-running the same create (same slug+owner+plan) returns the existing tenant (idempotent replay, tempPassword null).
- Slug conflict: 409 with a clear message.

### Edge Cases
- No invitation email exists (no mail sender) — the hand-off is manual.
- No provisioning state machine: a partially failed create has no retry/compensation UI (spec gap).

---

## STORY-003: Operator suspends a non-paying tenant

**Type**: medium
**Topic**: platform-console
**Persona**: Dev; tenant 60 days overdue.
**Goal**: Writes blocked, billing/audit access retained, reversible.
**Preconditions**: Tenant exists with a subscription.
**Ideal path**: 3 — Tenants, open tenant, suspend with reason.
**Alternate paths**: None; there is no scheduled suspension (spec gap).

### Steps
1. `/admin/tenants` -> open the tenant -> subscription and payment status.
2. Suspend -> status SUSPENDED with timestamp.
3. Tenant users can no longer sign in (host binding + ACTIVE gate); platform retains audit/billing access.
4. Later: restore -> ACTIVE, users can sign in again.

### Edge Cases
- Suspended tenant's owner tries to log in: generic failure; the UI does not explain "suspended — contact support".
- Deletion: soft delete with legal-hold checks; the demo-request flow has an anonymise option ("Anonymise PII (keep analytics)") that is separate from tenant purge.

---

## STORY-004: Operator verifies a customer's custom domain

**Type**: short
**Topic**: platform-console
**Persona**: Dev; Acme wants `hr.acme.in`.
**Goal**: Domain verified so host resolution accepts it.
**Preconditions**: Tenant active; DNS TXT to be added by the customer.
**Ideal path**: 3 — tenant detail, verify domain, confirm.
**Alternate paths**: None.

### Steps
1. Open tenant -> custom domain field -> save.
2. Customer adds the TXT record (expected token = tenant id).
3. Operator clicks verify -> `domainVerified` flips; unverified domains keep resolving as host misses.

### Edge Cases
- Domain already used by another tenant: uniqueness guard.
- Verification is operator-driven today; there is no customer self-service retry.

---

## STORY-005: Billing admin retries a failed payment

**Type**: short
**Topic**: platform-console
**Persona**: Dev handling a failed card.
**Goal**: Payment retried, status updated.
**Preconditions**: A Payment row with failure reason.
**Ideal path**: 3 — Billing, open payment, retry.
**Alternate paths**: Subscriptions page shows the subscription state; both surfaces needed for the full picture.

### Steps
1. `/admin/billing` -> payments list with status and failure reason.
2. Open the failed payment -> retry.
3. Status flips to PAID with provider reference, or fails again with a new reason.

### Edge Cases
- No dunning sequence, no invoice document, no credits/refunds (spec gaps) — retry is the only recovery action.

---

## STORY-006: Operator edits a plan's pricing and modules

**Type**: medium
**Topic**: platform-console
**Persona**: Dev; the Business plan gets a higher seat cap and the reports module.
**Goal**: Plan updated; existing subscriptions keep their snapshot.
**Preconditions**: Plans access.
**Ideal path**: 4 — Plans, open plan, edit pricing/modules, save, check snapshots.
**Alternate paths**: None.

### Steps
1. `/admin/plans` -> open the plan -> edit price (monthly/annual), per-seat price, included/max seats, modules, tiers JSON.
2. Save -> plan version bumped; public plan listing updates.
3. Existing subscriptions continue on their `SubscriptionSnapshot` (plan version pinned).
4. New signups get the new price.

### Edge Cases
- Editing a plan that tenants are on: snapshots protect history; there is no "notify tenants" or proration UI.
- Free plan module changes affect workspace nav visibility immediately (feature flags by module).

---

## STORY-007: Security lead reviews platform audit logs

**Type**: short
**Topic**: platform-console
**Persona**: Dev responding to a suspicious access report.
**Goal**: Who did what, on which tenant, from where.
**Preconditions**: Platform audit rows exist.
**Ideal path**: 3 — Audit logs, filter, read.
**Alternate paths**: Per-tenant audit logs live in the tenant's own Settings (separate surface, separate data).

### Steps
1. `/admin/audit-logs` -> list with actor email, action, entity type/id, summary, IP.
2. Filter by actor/action/date.
3. Correlate with tenant-level logs by switching surface (no cross-surface link today).

### Edge Cases
- No before/after diff, no reason field, no correlation id (spec gaps).
- Platform user sessions ("Active sessions") are visible but there is no platform MFA (spec gap).

---

## STORY-008: Operator resets a platform user's password

**Type**: short
**Topic**: platform-console
**Persona**: Dev; a platform user lost access.
**Goal**: Temporary password issued, never revealed in plain history.
**Preconditions**: Users access.
**Ideal path**: 3 — Users, open user, reset password.
**Alternate paths**: None.

### Steps
1. `/admin/users` -> open the user -> reset password.
2. Temporary password generated and shown once; must-change flag set.
3. User signs in and is forced to set a new password.

### Edge Cases
- No self-service forgot-password for platform users either.
- Deactivation vs deletion: deactivation keeps audit history.
