# Topic: Insights, search, command palette & settings

Surface: `/app/reports`, `/app/dashboard`, global search, command palette, `/app/settings`.

## STORY-001: Owner reads the monthly headcount report

**Type**: short
**Topic**: insights-and-settings
**Persona**: Priya checking whether hiring kept pace with plan.
**Goal**: Headcount trend and department split for the last 12 months.
**Preconditions**: `reports:read`; employees exist.
**Ideal path**: 3 — Reports, headcount tab, read chart + table.
**Alternate paths**: Dashboard "People by department" card shows a static slice of the same data.

### Steps
1. Reports -> headcount report -> period picker.
2. Read the trend chart (12 months) and the per-department table.
3. Export -> CSV text download of the current view.

### Edge Cases
- Export is CSV from the server (attachment framing + `reports.exported` audit row); XLSX/PDF are still client-side/print only.
- Date range outside data: empty chart, no explicit "no data in range" message.

---

## STORY-002: HR reviews attrition and tenure

**Type**: short
**Topic**: insights-and-settings
**Persona**: Meera preparing the quarterly HR review deck.
**Goal**: Attrition rate, average tenure, joiners/leavers.
**Preconditions**: Exit records exist.
**Ideal path**: 2 — Reports, attrition tab.
**Alternate paths**: Dashboard KPI strip shows headline numbers only.

### Steps
1. Reports -> attrition report -> period.
2. Read rate, joiners, leavers, average tenure.
3. Note the formula in the code (no on-screen formula disclosure — spec asks for documented metrics).

### Edge Cases
- Small cohorts: grouped custom reports suppress groups under 5 records with a notice; the fixed report charts are not cohort-masked yet.

---

## STORY-003: Payroll admin exports the payroll register

**Type**: short
**Topic**: insights-and-settings
**Persona**: Sana sending the December register to finance.
**Goal**: One CSV with per-employee totals.
**Preconditions**: Runs submitted/paid.
**Ideal path**: 3 — Reports, payroll tab, period, export.
**Alternate paths**: The run detail's own exports (CSV/advice/ECR/ESI/PT) are the canonical source; the report is the aggregate.

### Steps
1. Reports -> payroll report -> select period.
2. Read totals (average per run, employer cost, TDS).
3. Export -> CSV.

### Edge Cases
- Two surfaces export payroll data with different columns; the report export is not watermark-labelled (spec asks for watermarking on sensitive exports).

---

## STORY-004: Manager finds an employee via global search

**Type**: short
**Topic**: insights-and-settings
**Persona**: Vikram looking up a joiner's record from anywhere.
**Goal**: One search box, results grouped by type.
**Preconditions**: Session active.
**Ideal path**: 2 — command palette or search, type name, open result.
**Alternate paths**: Command palette (topbar) and the dedicated search page both search the same indexes.

### Steps
1. Press the palette trigger (or `/app/search`) -> type a name.
2. Results group employees, leave types, announcements, documents, jobs.
3. Open the employee -> detail page.

### Edge Cases
- Hidden sections return empty for non-authorized roles (session-scoped parity) — the user sees nothing rather than "no permission".
- Search across tenants is impossible by construction (tenant-scoped indexes).

---

## STORY-005: HR rebrands the workspace

**Type**: short
**Topic**: insights-and-settings
**Persona**: Priya applying the acquired company's brand.
**Goal**: Logo text + brand colour across the shell.
**Preconditions**: settings:manage.
**Ideal path**: 3 — Settings, branding, save.
**Alternate paths**: None.

### Steps
1. Settings -> "Branding" section -> company name, logo text, brand colour (preset or custom).
2. Save -> `BrandTheme` recolours the shell and the sidebar mark.
3. Verify on a second device (theme applies per session).

### Edge Cases
- Custom colour with poor contrast: no contrast check (a11y risk).
- Settings are tenant-scoped; platform branding is separate.

---

## STORY-006: Owner configures the statutory profile

**Type**: medium
**Topic**: insights-and-settings
**Persona**: Priya entering PF/ESI/PT registrations for the entity.
**Goal**: Statutory codes stored for payroll and Form 16.
**Preconditions**: settings:manage.
**Ideal path**: 3 — Settings, statutory profile, save.
**Alternate paths**: None.

### Steps
1. Settings -> statutory profile -> legal name, PAN, TAN, address, phone, deductor category, responsible person.
2. PF establishment code, ESI employer code, PT registration number.
3. Save -> used by payroll outputs and tax certificates.

### Edge Cases
- Wrong PAN format: validated with a pattern (the settings page shows formatted placeholders).
- No versioning of the statutory profile (spec asks for effective-dated rule data).

---

## STORY-007: Owner creates a custom role and assigns it

**Type**: medium
**Topic**: insights-and-settings
**Persona**: Priya; the office manager needs a narrow role.
**Goal**: Role with a chosen permission set, assigned to a member.
**Preconditions**: settings:manage.
**Ideal path**: 4 — Settings, custom roles, create with permissions, assign to member.
**Alternate paths**: Member row "Assign role" can pick a custom role directly.

### Steps
1. Settings -> "Custom roles" -> create role with name + permission set.
2. Save -> role listed.
3. Members -> choose member -> "Assign role" / "Change role" -> pick the custom role.
4. Member's nav and permission gates update on next session load.

### Edge Cases
- Granting a superset of one's own permissions: not guarded in the UI (privilege-escalation risk; server rank guards exist only for employee lifecycle).
- Removing a permission the member's open session still holds: takes effect on reload.

---

## STORY-008: Owner turns on maintenance mode before a release

**Type**: short
**Topic**: insights-and-settings
**Persona**: Priya freezing writes during a payroll patch.
**Goal**: Banner visible, writes blocked contextually.
**Preconditions**: settings:manage.
**Ideal path**: 3 — Settings, maintenance, enable with message.
**Alternate paths**: None.

### Steps
1. Settings -> maintenance -> enable with a message.
2. Every workspace shows the amber banner under the topbar.
3. Disable after the release.

### Edge Cases
- Maintenance does not block API writes by itself (it is a display banner today); the expectation "writes blocked" is not enforced.

---

## STORY-009: Auditor reads the tenant audit log

**Type**: short
**Topic**: insights-and-settings
**Persona**: Priya's auditor reviewing who changed payroll settings.
**Goal**: Filterable append-only log.
**Preconditions**: audit:read.
**Ideal path**: 3 — Settings, audit log, filter by actor/action.
**Alternate paths**: Platform audit log (admin host) covers platform-level actions, not tenant ones.

### Steps
1. Settings -> audit log -> list with actor email, role, action, entity, summary.
2. Filter by date/actor/action.
3. Open a row -> metadata JSON.

### Edge Cases
- No before/after diff and no correlation id (spec asks for both).
- Export of the audit log: not offered.

---

## STORY-010: New hire finds everything via the command palette

**Type**: short
**Topic**: insights-and-settings
**Persona**: Kavya who does not know where anything lives.
**Goal**: Jump to any screen by typing its name.
**Preconditions**: Session active.
**Ideal path**: 2 — palette trigger, type "leave", enter.
**Alternate paths**: Sidebar is the discoverable alternative; the palette mirrors the same permission-filtered items.

### Steps
1. Click the palette trigger in the topbar -> "Search workspace".
2. Type a partial label -> nav items + entity results.
3. Enter -> navigates; hover preloads the chunk.

### Edge Cases
- Palette search failure: "Try again" error state.
- Permission-filtered items are simply absent, which can read as "feature missing" rather than "no access".
