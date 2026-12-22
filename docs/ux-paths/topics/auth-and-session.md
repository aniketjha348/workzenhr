# Topic: Authentication & session security

Surface: tenant login (`/login` on `<tenant>.host`), platform login (`/admin/login` on `admin.host`),
forced password change (`ChangePasswordScreen`), MFA card in My Workspace, profile menu.

## STORY-001: HR admin signs in at the start of the day

**Type**: short
**Topic**: auth-and-session
**Persona**: Meera, HR_ADMIN, signs in at 9:05 with 14 leave requests waiting.
**Goal**: Get to the approvals inbox, not the dashboard.
**Preconditions**: Active tenant, verified email, no MFA enrolled.
**Ideal path**: 2 — credentials, land. Landing on the role's default route is the missing second half today (everyone lands on Dashboard or My Workspace).
**Alternate paths**: None; the login form is the only entry.

### Steps
1. Open `<tenant>.host` -> redirected to `/login` with "Sign in to your workspace".
2. Enter work email + password -> submit.
3. Land on Dashboard (HR has `employees:read`) -> sidebar shows People/Time/Finance.
4. Navigate to Approvals via sidebar or command palette -> inbox.

### Variations
- Multi-tenant user: the session is bound to the host tenant; opening another tenant host re-authenticates.
- Wrong tenant host: credentials rejected even though they work on the right host.

### Edge Cases
- 5 wrong passwords -> account locked 15 minutes; the toast does not say how long is left.
- Suspended tenant -> generic "Couldn't sign in"; the reason (tenant inactive) is not surfaced.

---

## STORY-002: Employee forgets the password and has no reset path

**Type**: short
**Topic**: auth-and-session
**Persona**: Ankit, EMPLOYEE, tries to sign in on a new phone.
**Goal**: Recover access without calling HR.
**Preconditions**: Account exists and is active.
**Ideal path**: 3 — "Forgot password?", enter email, use emailed link. The first step does not exist.
**Alternate paths**: HR can reset from Employees detail ("Reset password") which mints a temporary password — a person-mediated route, not self-service.

### Steps
1. Open login, enter email + a remembered password -> "Couldn't sign in".
2. Look for a reset link -> none on the page.
3. Call HR -> HR opens Employees > employee > "Reset password" and reads out a temporary password.
4. Sign in with the temporary password -> the workspace is replaced entirely by "Set a new password".

### Edge Cases
- Email verification pending: delivery-aware gate. When a verification mail was actually delivered, the workspace is blocked behind the verify page (tenant APIs answer 403); when no mail was delivered, the workspace stays usable with a verify banner, since the user may never have received it.

---

## STORY-003: Payroll admin enrols TOTP after a security nudge

**Type**: medium
**Topic**: auth-and-session
**Persona**: Sana, PAYROLL_ADMIN, told by the owner to turn on two-factor authentication.
**Goal**: Enrol an authenticator app and prove it works.
**Preconditions**: Signed in; My Workspace > Two-factor card visible (`MfaCard`).
**Ideal path**: 4 — open card, scan QR, enter 6 digits, confirm. The secret/QR is shown once.
**Alternate paths**: None in the UI; the same endpoints exist at `/api/v1/auth/mfa/*` for scripted use.

### Steps
1. Open My Workspace -> Two-factor authentication card shows "Not enabled".
2. Click to set up -> secret + otpauth URI (QR) returned once.
3. Scan with an authenticator app, enter the 6-digit code -> confirm enables MFA.
4. Sign out and back in -> login now asks for the code after the password.

### Variations
- Wrong code: rejected with an inline error; the secret stays valid.
- Disable: requires re-entering the account password -> clears the secret and MFA.

### Edge Cases
- Lost device: no recovery codes and no admin "reset MFA" action exist; only a HR password reset (which does not clear TOTP).
- Clock drift beyond ±1 step: valid codes rejected.

---

## STORY-004: Owner replaces a temporary password on first login

**Type**: short
**Topic**: auth-and-session
**Persona**: Priya, OWNER, just provisioned by the platform team with a temp password.
**Goal**: Set a real password and get to work.
**Preconditions**: `mustChangePassword = true` on the session.
**Ideal path**: 2 — new password + confirm.
**Alternate paths**: None; the gate blocks every `/app/*` route until it is cleared.

### Steps
1. Sign in with the temporary password -> full-screen "Set a new password" replaces the workspace.
2. Enter new + confirm (rule: at least 8 characters, letters and numbers) -> submit.
3. Workspace loads normally; the gate never appears again.

### Edge Cases
- Password equal to the temp password: allowed today (no reuse check surfaced).
- Page refresh mid-change: the gate reappears, previous input lost.

---

## STORY-005: Platform operator signs into the admin console

**Type**: short
**Topic**: auth-and-session
**Persona**: Dev, platform support, on `admin.workzenhr.example`.
**Goal**: Reach the tenant list to check a blocked signup.
**Preconditions**: PlatformUser active; admin host.
**Ideal path**: 2 — credentials, tenants list.
**Alternate paths**: Opening `/admin` on the tenant host rewrites to `/app/dashboard` (NotFound) — there is no cross-surface link, which is intentional isolation.

### Steps
1. Open `admin.host` -> "Internal administration console" login ("Meridian Platform").
2. Enter platform email + password -> console opens on Dashboard.
3. Sidebar: Dashboard, Tenants, Subscriptions, Billing, Plans, Users, Audit logs, Monitoring, Settings.

### Edge Cases
- Platform account has no MFA option at all (`platform_user` has no TOTP columns) — a security review finding, not a UI bug.
- Lockout applies the same way (5 failures / 15 minutes).

---

## STORY-006: Manager signs out on a shared shop-floor PC

**Type**: short
**Topic**: auth-and-session
**Persona**: Vikram, TEAM_LEAD, at a kiosk used by three shift supervisors.
**Goal**: Leave no session behind.
**Preconditions**: Signed in on a shared machine.
**Ideal path**: 2 — profile menu, sign out.
**Alternate paths**: Session expiry (30-day cookie) is the only fallback; there is no "sign out other devices".

### Steps
1. Click the profile menu (avatar) -> account menu with sign out.
2. Sign out -> returns to login; cookie cleared.

### Edge Cases
- No "active sessions" list exists for the user, so a forgotten kiosk session cannot be reviewed or revoked from the UI (only an exit/suspend event revokes sessions server-side).

---

## STORY-007: Owner suspends a departing contractor's access

**Type**: medium
**Topic**: auth-and-session
**Persona**: Priya, OWNER; a contractor leaves mid-day with a live session.
**Goal**: Cut access immediately.
**Preconditions**: Contractor has an employee record with a login.
**Ideal path**: 3 — Employees > employee > change status/exit, confirm. Session revocation must happen with it.
**Alternate paths**: Deactivate via quick status action; full exit via Onboarding & Exit. Both end in the same revoked login, but they are two different screens.

### Steps
1. Employees list -> search the contractor by name -> open detail.
2. Use the status action -> choose exit/deactivate -> confirm (rank/OWNER guards apply).
3. Login is disabled and sessions are revoked server-side -> the contractor's next request gets 401.
4. Reinstate later -> login re-enabled, but the old session is gone and they must sign in again.

### Edge Cases
- Contractor is the only user with payroll access: no "you are removing the last payroll admin" warning exists.
- Self-exit by the last OWNER: not blocked by the UI, only by rank rules in the service.
