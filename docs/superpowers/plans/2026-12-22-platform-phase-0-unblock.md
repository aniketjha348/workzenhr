# Platform Completion Phase 0 (Unblock) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** New owners are never trapped by undeliverable verification mail, payroll fails closed by default, and WFH / employee-profile approval chains actually run end to end.

**Architecture:** The email-verification gate becomes delivery-aware: a monotonic `email_verification_delivered` flag on `tenant_user` is set only when `MailPort` reports a successful send, and the HTTP boundary only rejects unverified users whose verification mail was actually delivered. The payroll attendance-feed default flips to fail-closed, and the approval module CHECK constraints are widened by additive Flyway migrations so the modules the UI already offers can be saved and executed.

**Tech Stack:** Next.js 16 / React 19 / Tailwind v4 (frontend, Bun tests), Java 25 / Spring Boot / JPA / Flyway / PostgreSQL 16 (backend, Maven), Playwright e2e.

**Spec:** `docs/superpowers/specs/2026-12-22-platform-completion-design.md`

## Global Constraints

- Frontend checks before push: `cd frontend && npx tsc --noEmit`, `npx eslint .`, `bun test`.
- Backend checks before push: `cd backend && bash ./mvnw -B -ntp test`.
- DB-backed tests are opt-in: they run only with `WORKZENHR_VERIFY_DB_URL` set (CI `backend-integration` job runs `mvn test -Dtest='*IntegrationTest,SchemaMigrationVerificationTest'`).
- App-module styling guardrails: `rounded-lg` / `shadow-xs` only; semantic status tokens, no raw palette colours.
- Migrations are additive; the next free versions are `V77` and `V78`.
- No secrets committed; no attribution trailers in commits.
- Preserve pinned e2e assertions (`Workspace navigation`, sidebar labels, single `h1` on dashboard).
- Monotonic flag rule: `email_verification_delivered` may go `false → true` but never `true → false`.

## Review Focus

- An owner whose verification mail failed can still reach the workspace (banner instead of a lock).
- A failed resend after a successful one never re-locks the gate.
- Existing unverified rows unlock once on deploy (default `false`) instead of staying trapped.
- Payroll with an attendance-feed error fails loudly in the default configuration.
- A WFH workflow can be saved and a WFH chain started against real Postgres.

---

### Task 1: Backend delivery-aware verification gate

**Files:**
- Create: `backend/src/main/resources/db/migration/V77__email_verification_delivery.sql`
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/domain/TenantUser.java:59`
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/application/EmailVerificationService.java:75-86`
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/application/CurrentUser.java:23-43`
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/api/AuthSessionFilter.java:227-233`
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/api/ServerIdentityBoundaryFilter.java:153-157`
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/application/TenantSessionUser.java:8-23`
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/application/SessionServiceImpl.java:77-80`
- Test: `backend/src/test/java/com/workzenhr/modules/auth/api/ServerIdentityBoundaryFilterEmailVerificationTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/auth/application/EmailVerificationServiceTest.java`

**Interfaces:**
- Consumes: existing `MailPort.MailResult.isSent()`, `TenantUserRepository.save(TenantUser)`.
- Produces: `TenantUser#getEmailVerificationDelivered(): Boolean` and `#setEmailVerificationDelivered(Boolean)`; `CurrentUser.emailVerificationDelivered(): boolean`; `TenantSessionUser.emailVerificationDelivered()` serialized as `emailVerificationDelivered` in the session payload.

- [ ] **Step 1: Write the failing boundary test**

In `ServerIdentityBoundaryFilterEmailVerificationTest`, change `bindUser(boolean emailVerified)` to `bindUser(boolean emailVerified, boolean delivered)` and pass the new `CurrentUser` field. Keep `unverifiedOwnerCannotReachTenantDataApis` by binding `(false, true)`. Add:

```java
@Test
void unverifiedOwnerWhoseMailFailedCanReachTenantDataApis() throws Exception {
    bindUser(false, false);
    AtomicBoolean chainCalled = new AtomicBoolean();

    MockHttpServletResponse response = new MockHttpServletResponse();
    new ServerIdentityBoundaryFilter("admin.example.com")
            .doFilter(request(), response, (FilterChain) (req, res) -> chainCalled.set(true));

    assertThat(chainCalled).isTrue();
    assertThat(response.getStatus()).isEqualTo(200);
}
```

- [ ] **Step 2: Write the failing delivery-flag tests**

In `EmailVerificationServiceTest`, give the fake mail port a mutable `MailResult` (leave the existing fakes otherwise intact) and add:

```java
@Test
void resendMarksDeliveredOnlyAfterSuccessfulSend() {
    // fake port returns MailResult.sent()
    svc.resendVerification(user);
    assertEquals(Boolean.TRUE, user.getEmailVerificationDelivered());
}

@Test
void failedResendNeverClearsDelivered() {
    user.setEmailVerificationDelivered(true);
    // fake port returns MailResult.failed("554 ...")
    svc.resendVerification(user);
    assertEquals(Boolean.TRUE, user.getEmailVerificationDelivered());
}
```

- [ ] **Step 3: Run the tests and confirm they fail**

Run: `cd backend && bash ./mvnw -B -ntp test -Dtest='ServerIdentityBoundaryFilterEmailVerificationTest,EmailVerificationServiceTest'`
Expected: compilation failure (`emailVerificationDelivered` / `getEmailVerificationDelivered` not defined).

- [ ] **Step 4: Add the migration**

`V77__email_verification_delivery.sql`:

```sql
-- Gate on proven mail delivery: an owner whose verification mail could not be
-- sent is not locked out of the workspace they just created. Existing rows
-- default to false (unlock once); the flag is monotonic afterwards.
alter table tenant_user
    add column email_verification_delivered boolean not null default false;
```

- [ ] **Step 5: Add the entity field and accessors**

In `TenantUser` next to `emailVerified` (follow the surrounding accessor style):

```java
private Boolean emailVerificationDelivered;

public Boolean getEmailVerificationDelivered() { return emailVerificationDelivered; }

public void setEmailVerificationDelivered(Boolean emailVerificationDelivered) {
    this.emailVerificationDelivered = emailVerificationDelivered;
}
```

- [ ] **Step 6: Extend `CurrentUser`**

Append `boolean emailVerificationDelivered` as the last record component. Keep the existing 10-arg compatibility constructor (defaults `emailVerified=true`) and add an 11-arg one that defaults `emailVerificationDelivered=true`, so existing callers compile unchanged.

- [ ] **Step 7: Map the field in `AuthSessionFilter`**

Tenant branch (line ~233):

```java
permissions, SessionScope.TENANT,
user.getEmailVerified() == null || Boolean.TRUE.equals(user.getEmailVerified()),
Boolean.TRUE.equals(user.getEmailVerificationDelivered()));
```

The platform branch keeps the compatibility constructor.

- [ ] **Step 8: Make the boundary gate delivery-aware**

`ServerIdentityBoundaryFilter` (line ~153):

```java
if (!user.emailVerified() && user.emailVerificationDelivered()) {
    reject(... EMAIL_VERIFICATION_REQUIRED ...);
    return;
}
```

- [ ] **Step 9: Expose the flag in the tenant session payload**

Add `boolean emailVerificationDelivered` to `TenantSessionUser` (compat constructor defaults `true`), and pass `user.emailVerificationDelivered()` from `SessionServiceImpl#tenantPayload`.

- [ ] **Step 10: Set the flag monotonically in `EmailVerificationService.resendVerification`**

After `MailPort.MailResult delivery = deliverVerificationMail(user, raw);`:

```java
boolean sent = delivery != null && delivery.isSent();
if (sent && !Boolean.TRUE.equals(user.getEmailVerificationDelivered())) {
    user.setEmailVerificationDelivered(true);
    tenantUserRepository.save(user);
}
```

- [ ] **Step 11: Run the tests and the full backend suite**

Run: `cd backend && bash ./mvnw -B -ntp test -Dtest='ServerIdentityBoundaryFilterEmailVerificationTest,EmailVerificationServiceTest'` → PASS
Run: `cd backend && bash ./mvnw -B -ntp test` → PASS

- [ ] **Step 12: Commit**

```bash
git add backend/src/main/resources/db/migration/V77__email_verification_delivery.sql \
  backend/src/main/java/com/workzenhr/modules/auth \
  backend/src/test/java/com/workzenhr/modules/auth
git commit -m "fix(auth): gate email verification on proven mail delivery"
```

---

### Task 2: Frontend honesty for the delivery-aware gate

**Files:**
- Modify: `frontend/src/modules/auth/types.ts:5-21`
- Modify: `frontend/src/components/layout/AppRoot.tsx:243-249`
- Create: `frontend/src/modules/tenant-workspace/ui/EmailVerificationBanner.tsx`
- Modify: `frontend/src/modules/tenant-workspace/ui/TenantApp.tsx` (render the banner directly under the topbar)
- Test: `frontend/tests/modules/tenant-workspace/email-verification-banner.test.tsx`

**Interfaces:**
- Consumes: `emailVerificationDelivered?: boolean` on `TenantSessionPayload["user"]` (Task 1), `Link` from `@/components/layout/router.client`.
- Produces: `EmailVerificationBanner()` React component.

- [ ] **Step 1: Write the failing component test**

```tsx
import { render, screen } from "@testing-library/react";
import { describe, expect, test } from "bun:test";
import { EmailVerificationBanner } from "@/modules/tenant-workspace/ui/EmailVerificationBanner";

// Follow the existing wrapper/mocks used by tests under
// tests/modules/tenant-workspace (router Link mock if needed).
describe("EmailVerificationBanner", () => {
  test("prompts the owner to verify with a link to the verify page", () => {
    render(<EmailVerificationBanner />);
    expect(screen.getByRole("status")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /verify/i })).toHaveAttribute("href", "/verify-email");
  });
});
```

- [ ] **Step 2: Run it and confirm it fails**

Run: `cd frontend && bun test tests/modules/tenant-workspace/email-verification-banner.test.tsx`
Expected: FAIL (module not found).

- [ ] **Step 3: Implement the banner**

`role="status"`, `rounded-lg border border-warning/30 bg-warning-subtle px-4 py-2 text-xs font-medium text-warning-foreground dark:text-warning` (same treatment the maintenance banner uses), copy: “Your email isn’t verified yet. Some account actions may be limited.” plus a `Link to="/verify-email"` labelled “Verify email”.

- [ ] **Step 4: Wire the gate and the banner**

- `types.ts`: add `emailVerificationDelivered?: boolean;` next to `emailVerified`.
- `AppRoot.tsx`: gate only when the mail was delivered:
  `if (me.tenant.user.emailVerified === false && me.tenant.user.emailVerificationDelivered === true)`.
- `TenantApp.tsx`: `{session?.user.emailVerified === false && <EmailVerificationBanner />}` right below `</header>` (above the maintenance banner slot is fine).

- [ ] **Step 5: Run the frontend gate**

Run: `cd frontend && npx tsc --noEmit && npx eslint . && bun test`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add frontend/src frontend/tests/modules/tenant-workspace/email-verification-banner.test.tsx
git commit -m "fix(web): unblock unverified owners when the mail was not delivered"
```

---

### Task 3: Payroll attendance feed is fail-closed by default

**Files:**
- Modify: `backend/src/main/resources/application.yml:140-141`
- Test: `backend/src/test/java/com/workzenhr/modules/payroll/application/PayrollConfigDefaultsTest.java` (create)

**Interfaces:**
- Consumes: `workzenhr.payroll.attendance-feed.fail-closed` read by `PayrollRunServiceImpl:114`.
- Produces: nothing new; the shipped default becomes `true`.

- [ ] **Step 1: Write the failing config test**

```java
package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** The shipped default must match the code's documented fail-closed contract. */
class PayrollConfigDefaultsTest {

    @Test
    @SuppressWarnings("unchecked")
    void attendanceFeedFailClosedDefaultsToTrue() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("application.yml")) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> workzenhr = (Map<String, Object>) root.get("workzenhr");
            Map<String, Object> payroll = (Map<String, Object>) workzenhr.get("payroll");
            Map<String, Object> feed = (Map<String, Object>) payroll.get("attendance-feed");
            assertThat(feed.get("fail-closed"))
                    .isEqualTo("${WORKZENHR_PAYROLL_ATTENDANCE_FAIL_CLOSED:true}");
        }
    }
}
```

Note: `application.yml` also contains a `${...}` placeholder that SnakeYAML loads as a plain string, so no Spring context is needed.

- [ ] **Step 2: Run it and confirm it fails**

Run: `cd backend && bash ./mvnw -B -ntp test -Dtest=PayrollConfigDefaultsTest`
Expected: FAIL (actual `...:false}`).

- [ ] **Step 3: Flip the default**

`application.yml`:

```yaml
    attendance-feed:
      fail-closed: "${WORKZENHR_PAYROLL_ATTENDANCE_FAIL_CLOSED:true}"
```

Also check `.env.example` / docs for a `...FAIL_CLOSED=false` mention and update it to `true`.

- [ ] **Step 4: Run the payroll tests**

Run: `cd backend && bash ./mvnw -B -ntp test -Dtest='PayrollConfigDefaultsTest,PayrollRunServiceImplComputeTest'`
Expected: PASS (the existing `attendanceFeedFailureFailsClosedWhenFlagEnabled` still passes).

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/application.yml backend/src/test/java/com/workzenhr/modules/payroll/application/PayrollConfigDefaultsTest.java
git commit -m "fix(payroll): default the attendance feed to fail closed"
```

---

### Task 4: Approval module CHECK constraints accept WFH and EMPLOYEE_PROFILE

**Files:**
- Create: `backend/src/main/resources/db/migration/V78__approval_wfh_profile_modules.sql`
- Test: `backend/src/test/java/com/workzenhr/integration/ApprovalModuleConstraintIntegrationTest.java` (create)

**Interfaces:**
- Consumes: `ApprovalWorkflow` entity/repository (`module` is a plain string), `WORKZENHR_VERIFY_DB_URL` opt-in pattern from `TenantScopedFlowsIntegrationTest`.
- Produces: DB constraints allowing `LEAVE, ATTENDANCE_CORRECTION, EXPENSE, LETTER, EXIT, WFH, EMPLOYEE_PROFILE` on `approval_workflow.module` and `approval_step.module`.

- [ ] **Step 1: Write the failing integration test**

Mirror the class-level wiring of `TenantScopedFlowsIntegrationTest` (`@SpringBootTest(webEnvironment = MOCK)`, `@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")`, `@DynamicPropertySource` datasource). Insert directly with `JdbcTemplate` so the test is independent of the entity:

```java
@Test
void approvalTablesAcceptWfhAndEmployeeProfileModules() {
    for (String module : new String[]{"WFH", "EMPLOYEE_PROFILE"}) {
        jdbc.update("insert into approval_workflow (id, module, name, is_active, tenant_id) "
                + "values (?, ?, ?, true, ?)", "wf-" + module, module, module, tenantId);
        jdbc.update("insert into approval_step (id, module, status, tenant_id) "
                + "values (?, ?, 'PENDING', ?)", "step-" + module, module, tenantId);
    }
}

@Test
void approvalTablesStillRejectUnknownModules() {
    assertThatThrownBy(() -> jdbc.update(
            "insert into approval_workflow (id, module, name, is_active, tenant_id) "
                    + "values ('bad', 'NOPE', 'bad', true, ?)", tenantId))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
}
```

The test class must bind the tenant like the existing integration test does (read its `@BeforeEach` and reuse the same tenant/user seeding).

- [ ] **Step 2: Run it and confirm it fails**

Run (with a disposable DB, same docker command as `TenantScopedFlowsIntegrationTest`'s javadoc):
`WORKZENHR_VERIFY_DB_URL=... bash ./mvnw -B -ntp test -Dtest=ApprovalModuleConstraintIntegrationTest`
Expected: FAIL on the CHECK constraint for `WFH`.

- [ ] **Step 3: Add the migration**

`V78__approval_wfh_profile_modules.sql`:

```sql
-- The approvals UI offers WFH and EMPLOYEE_PROFILE, and the services already
-- accept them; V1's inline CHECKs did not. Widen them additively.
alter table approval_workflow drop constraint approval_workflow_module_check;
alter table approval_workflow add constraint approval_workflow_module_check
    check (module in ('LEAVE','ATTENDANCE_CORRECTION','EXPENSE','LETTER','EXIT','WFH','EMPLOYEE_PROFILE'));

alter table approval_step drop constraint approval_step_module_check;
alter table approval_step add constraint approval_step_module_check
    check (module in ('LEAVE','ATTENDANCE_CORRECTION','EXPENSE','LETTER','EXIT','WFH','EMPLOYEE_PROFILE'));
```

Note: Postgres names inline column checks `<table>_<column>_check`; confirm with `\d approval_workflow` on the migrated DB if a name differs.

- [ ] **Step 4: Re-run the integration test**

Run: same command as Step 2
Expected: PASS (both tests).

- [ ] **Step 5: Run the full backend suite**

Run: `cd backend && bash ./mvnw -B -ntp test`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/resources/db/migration/V78__approval_wfh_profile_modules.sql \
  backend/src/test/java/com/workzenhr/integration/ApprovalModuleConstraintIntegrationTest.java
git commit -m "fix(approvals): allow WFH and employee-profile workflow modules"
```

---

## Execution notes

- Phases 1-3 get their own plans after Phase 0 is merged (`docs/superpowers/specs/2026-12-22-platform-completion-design.md`).
- The CloudWatch alarm on the `Mail send failed` log pattern is an ops action (AWS CLI), not a repo change; do it after deploy.
- Task 1 changes the session payload additively (`emailVerificationDelivered`); older frontends ignore unknown fields.
