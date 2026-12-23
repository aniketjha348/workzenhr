# Phase 3c (Persistent Mail Outbox + Invitation Mail) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Failed non-credential mail is durably queued and retried with exponential backoff, and the two invitation surfaces (operator-created owner, preboarding candidate) actually email their one-time credentials/links.

**Architecture:** `MailPort` stays the single synchronous contract. `MailPortConfiguration` now exposes two beans: a `mailTransport` (SMTP or log-only, unchanged selection) and a `@Primary` `mailPort` that wraps it in `OutboxMailPort`. The wrapper retries only `FAILED` sends of non-credential categories (verification/reset stay synchronous because their delivered flag must reflect a real transport attempt); failures become rows in the new `mail_outbox` table (V81, tenant RLS like every tenant table). A `MailOutboxWorkerJob` (`WorkerJobPort`) drains due rows through the raw transport with exponential backoff and a terminal failure cap. Invitation mail is best-effort from the owning services through the same `MailPort`, so it is covered by the outbox automatically.

**Tech Stack:** Java 25 / Spring Boot / JPA / Flyway / PostgreSQL 16 (backend, Maven), Next.js 16 / React 19 (frontend unchanged), Bun tests.

**Spec:** `docs/superpowers/specs/2026-12-22-platform-completion-design.md` (Phase 3 mail bullet + builder-check resolution 9)

## Global Constraints

- Backend gate: `cd backend && .\mvnw.cmd -o -B -ntp test` must be `BUILD SUCCESS`.
- Frontend gate (unchanged this slice): `bun run tsc --noEmit`, `bunx eslint .`, `bun test` in `frontend/`.
- Credential mail (`EMAIL_VERIFICATION`, `PASSWORD_RESET`) is never enqueued: its callers rely on the synchronous result to set delivery-aware flags. Bounces never set those flags.
- Never log or return a mail body, token or temporary password. Mail bodies may carry secrets; `MailPort` already forbids logging them.
- The outbox is a retry aid, not a truth source: a send is reported `SENT` only when the transport accepted it. A failed enqueue never turns a failed send into a success.
- Migration V81 is additive: one new table, RLS + grants following V52 conventions.
- Commits: plain subject + body, no attribution trailers; check `git status` for untracked dependencies.

## Review Focus

- A failed verification or password-reset send must NOT be enqueued (the delivered flag stays false and the caller can retry synchronously).
- A failed `NOT_CONFIGURED` send must not be retried forever (only transport `FAILED` is enqueued; unconfigured deployment stays honest).
- A retry that succeeds must mark the row SENT once; a retry that fails must back off, cap at the max attempts and never send twice.
- The outbox wrapper must return the transport's original result even when persisting the retry row throws.
- An invitation mail failure must never roll back the tenant/owner/preboarding write (mail is best-effort, the temp password/token is still returned once).
- Invitation mail must go to the owner/candidate address on record and never include another tenant's data.

---

### Task 1: Outbox persistence, backoff and retry worker

**Files:**
- Create: `backend/src/main/resources/db/migration/V81__mail_outbox.sql`
- Create: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/MailOutboxEntry.java`
- Create: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/MailOutboxRepository.java`
- Create: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/MailOutboxStore.java`
- Create: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/MailRetryBackoff.java`
- Create: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/OutboxMailPort.java`
- Create: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/MailOutboxWorkerJob.java`
- Modify: `backend/src/main/java/com/workzenhr/platform/tenant/MailPort.java` (add `INVITATION`)
- Modify: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/MailPortConfiguration.java`
- Test: `backend/src/test/java/com/workzenhr/platform/infrastructure/mail/MailRetryBackoffTest.java`
- Test: `backend/src/test/java/com/workzenhr/platform/infrastructure/mail/OutboxMailPortTest.java`
- Test: `backend/src/test/java/com/workzenhr/platform/infrastructure/mail/MailOutboxStoreTest.java`
- Test: `backend/src/test/java/com/workzenhr/platform/infrastructure/mail/MailOutboxWorkerJobTest.java`

**Interfaces:**
- `mail_outbox` columns: `id varchar(255) pk`, `tenant_id varchar(255)`, `to_address varchar(320) not null`, `subject varchar(500) not null`, `html_body text`, `text_body text`, `category varchar(64)`, `status varchar(32) not null default 'PENDING'` (CHECK PENDING/SENT/FAILED), `attempts integer not null default 0`, `next_attempt_at timestamp(6) not null default now()`, `last_error varchar(1000)`, `created_at/updated_at/sent_at timestamp(6)`, body CHECK, index `(status, next_attempt_at)`, RLS policy `tenant_id = current_setting('app.tenant_id', true)`, grants to `workzenhr_app`/`workzenhr_platform`.
- `MailRetryBackoff`: `MAX_ATTEMPTS = 8`, `delayFor(int attemptsAlreadyMade)` = `5m * 2^(attempts-1)` capped at `6h` (attempt 1 -> 5m, 2 -> 10m, 7+ -> 6h).
- `MailOutboxStore`: `MailOutboxEntry enqueue(MailPort.MailRequest request, String lastError)` (status PENDING, attempts 1, next attempt now + delayFor(1)); `List<MailOutboxEntry> due(Instant now)` (oldest first, max 50); `void markSent(MailOutboxEntry entry, Instant now)`; `void markRetry(MailOutboxEntry entry, String error, Instant now)` (attempts+1, next attempt now + delayFor(new attempts)); `void markFailed(MailOutboxEntry entry, String error, Instant now)`.
- `OutboxMailPort implements MailPort`: send through `transport`; if the result is `FAILED` and the category is not `EMAIL_VERIFICATION`/`PASSWORD_RESET`, try `store.enqueue(request, detail)`; a store exception is logged and the original result is returned.
- `MailOutboxWorkerJob implements WorkerJobPort` (`JOB_NAME = "mail-outbox"`): drains `store.due(now)` through the `mailTransport` bean; success -> `markSent`; failure with `attempts < MAX_ATTEMPTS` -> `markRetry`; at the cap -> `markFailed`; transport exception is handled like a failure; returns an aggregate message.

- [ ] **Step 1: Write failing tests.** `MailRetryBackoffTest`: exact delays for attempts 1/2/3, cap at 6h, invalid attempt treated as 1. `OutboxMailPortTest`: SENT passes through untouched; FAILED enqueues once and returns the same FAILED result; FAILED `EMAIL_VERIFICATION`/`PASSWORD_RESET` never enqueues; NOT_CONFIGURED/INVALID never enqueue; a store exception is swallowed and still returns FAILED. `MailOutboxStoreTest`: enqueue maps every field, truncates `last_error` at 1000, markRetry increments and schedules the backoff, markFailed is terminal. `MailOutboxWorkerJobTest`: due row SENT -> markSent; due row FAILED -> markRetry; due row at `MAX_ATTEMPTS` -> markFailed; transport throws -> markRetry; no due rows -> honest no-op message.
- [ ] **Step 2: Run the tests, confirm compile/failure RED.**
- [ ] **Step 3: Implement** V81, entity/repository, calculator, store, wrapper and worker.
- [ ] **Step 4: Rewire `MailPortConfiguration`** into `@Bean("mailTransport") MailPort mailTransport(...)` (existing body) plus `@Bean @Primary MailPort mailPort(@Qualifier("mailTransport") MailPort transport, MailOutboxStore store)` returning `new OutboxMailPort(transport, store)`. `MailDiagnosticsRecorder` stays on the transport.
- [ ] **Step 5: Run focused tests, then the full backend suite; commit** `Add persistent mail outbox with retry worker`.

---

### Task 2: Invitation mail for owners and preboarding candidates

**Files:**
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/TenantServiceImpl.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/lifecycle/application/PreboardingServiceImpl.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/lifecycle/application/PreboardingInviteResponseDto.java` (javadoc only)
- Test: `backend/src/test/java/com/workzenhr/modules/platformadmin/application/TenantServiceImplTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/lifecycle/application/PreboardingServiceImplTest.java`

**Interfaces:**
- `TenantServiceImpl#setMailPort(MailPort)` and `#setTenantSuffix(String)` optional setters. After the owner user is saved (and only when a temp password was minted), send `MailPort.MailRequest(tenantId, ownerEmail, "Your WorkZen HR workspace is ready", null, text, MailPort.INVITATION)`; text carries workspace name, `https://{slug}.{suffix}/login`, email, the temporary password and the forced-change instruction. Never log the password; a mail failure only logs a warning.
- `PreboardingServiceImpl#setMailPort(MailPort)` and `#setAppBaseUrl(String)` optional setters. After `invite`/`reinvite` persist the raw token, send to `record.getEmail()` with the link `{base}/preboarding/{recordId}#t={urlEncodedToken}` when a base URL is configured (token text only otherwise), category `INVITATION`; blank candidate email or a mail failure is skipped with a warning (never the token in logs).

- [ ] **Step 1: Write failing tests.** `TenantServiceImplTest`: createTenant sends one INVITATION mail to the owner with the login URL and temp password; a throwing/failed MailPort does not fail creation and still returns the temp password; no mail when no owner was minted. `PreboardingServiceImplTest`: invite sends a mail to the candidate containing the record link + token; reinvite sends a fresh one; blank email sends nothing; failed mail does not fail the invite.
- [ ] **Step 2: Run them, confirm failures.**
- [ ] **Step 3: Implement** the optional setters and best-effort sends.
- [ ] **Step 4: Run focused tests, then the full backend suite; commit** `Send owner and preboarding invitation mail`.

---

### Task 3: Documentation

**Files:**
- Modify: `docs/modules/auth.md` (mail outbox + owner invite)
- Modify: `docs/modules/lifecycle.md` (preboarding invite mail)
- Modify: `docs/modules/expenses.md` only if the outbox changes what its mail sections say (it does not).

- [ ] **Step 1: Document** the outbox design (synchronous contract preserved, retry only for non-credential FAILED sends, backoff/cap, worker job name, RLS), the invitation mails and their best-effort semantics, and the known gap: SES bounce/complaint handling needs a production SES + SNS subscription and is not wired yet.
- [ ] **Step 2: Run the full gate (backend + frontend) and commit** `Document the mail outbox and invitations`.

## Self-Review

- Spec coverage: persistent outbox with retry/backoff (Task 1); invitation mail for operator-created owners and preboarding links (Task 2); bounce/complaint handling is explicitly documented as blocked on production SES/SNS (Task 3) rather than faked.
- Type consistency: `MailOutboxStore` methods used by both the wrapper and the worker are defined once in Task 1; invitation tasks only consume `MailPort`.
- Review Focus lines map to `OutboxMailPortTest`, `MailOutboxWorkerJobTest` and the two invitation test classes.
- Proportion: the outbox task carries the durability logic; invitations stay small and best-effort.
