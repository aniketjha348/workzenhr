# Topic: Public site → trial signup

Surface: apex host (`MarketingApp`, `/demo`, `/careers`, `/signup`). Personas: HR lead (buyer), candidate, AE.

## STORY-001: HR lead sizes up the product and checks pricing

**Type**: short
**Topic**: public-site-and-signup
**Persona**: Priya, HR head at a 120-person Pune manufacturer; comparing three HRMS vendors on a Friday afternoon.
**Goal**: Decide in one visit whether WorkZen HR covers payroll + attendance and what it costs.
**Preconditions**: None; apex host loads the marketing page.
**Ideal path**: 3 — land, pick the plan that matches headcount from the pricing section, read the CTA and stop. One scroll plus one decision.
**Alternate paths**: Pricing also reachable from the top nav anchor and from the hero CTA ("Book a demo"); none of them deep-links to a specific plan, so pricing is one canonical section.

### Steps
1. Open the apex site -> hero with tagline "HR, payroll and people ops in one platform" and primary CTA.
2. Scroll through feature sections -> modules listed with icons; no per-module detail page.
3. Reach the pricing section -> plan cards (Free/Starter, Professional, Business, Enterprise) with prices and headline limits.
4. Judge plan fit by seat count -> plan cards state included seats; exact per-seat math needs the signup flow.

### Variations
- Comparison shopper: opens careers page instead of pricing to check the company is real -> sees live openings.
- Mobile: sections stack, nav collapses into a sheet.

### Edge Cases
- No pricing plan loaded from the API: section renders empty rather than an error (no visible retry).

---

## STORY-002: HR lead books a demo instead of self-serving

**Type**: short
**Topic**: public-site-and-signup
**Persona**: Priya; her CFO wants a walkthrough before any signup.
**Goal**: Get a sales callback without creating an account.
**Preconditions**: Apex host; `/demo` route.
**Ideal path**: 2 — open the demo form, submit 6 fields. Email + company are enough for a callback.
**Alternate paths**: Hero CTA and the closing CTA both route to `/demo`; same form, no alternate capture.

### Steps
1. Click "Book a demo" -> `/demo` with fields: name, work email, company, company size, website, message.
2. Fill name/email/company/size -> required-field validation on submit.
3. Submit -> success state confirming the request; no calendar picker, no date choice.

### Variations
- Message left blank -> accepted; the field is optional.

### Edge Cases
- Duplicate email: the API accepts the request again (no duplicate guard surfaced to the user).
- No acknowledgement email is sent (no mail provider in-tree) — the confirmation is on-screen only.

---

## STORY-003: Owner creates a workspace from scratch

**Type**: long
**Topic**: public-site-and-signup
**Persona**: Priya's HR ops lead, Ravi, asked to stand up a trial tenant for 40 employees before Monday.
**Goal**: A working tenant with a slug and an owner login, ready for the first employee.
**Preconditions**: No account; apex host; knows the company's preferred subdomain.
**Ideal path**: 5 — company + slug (auto-suggested), owner email/password, submit, sign in, dashboard checklist. Plan and company profile are deferred.
**Alternate paths**: Signup reachable from hero CTA and login page link; both land on the same `/signup`.

### Steps
1. Click "Start free trial" -> `/signup` (Workspace step).
2. Enter company name -> subdomain slug auto-derived; the field shows "Checking availability…" then available/taken.
3. Adjust the slug manually -> availability re-checked after the debounce.
4. Continue -> owner account: full name, work email, password, confirm password -> client validation on strength/match.
5. Submit -> workspace is provisioned on the free Starter plan; the browser is sent to the workspace's own login page.
6. Sign in (and verify the email when prompted) -> Dashboard shows the setup checklist; seeded department, location, leave types, shift and holidays are already ticked.
7. Pick the first remaining checklist row (e.g. "Add your team members") -> the empty state offers the primary action.

### Variations
- Slug taken: inline error, the form keeps all other values and returns to the Workspace step.
- `?plan=<paid>` deep link from pricing: the account step explains that the paid plan needs a payment step and the workspace starts free; plan changes happen under Billing.
- Industry / company size omitted: they are editable later under Settings → Organization (the profile checklist row links there).
- Browser refresh before submit: form state is lost.

### Edge Cases
- Slug with spaces/uppercase: normalized by the API; the field shows the normalized value after the debounce.
- Provisioning partially fails: the step error explains the failure; resubmitting the form retries.
- No base domain (single-host sandbox): signup keeps the session in place and opens `/app` instead of the workspace login page.

---

## STORY-004: Candidate applies through the public careers page

**Type**: medium
**Topic**: public-site-and-signup
**Persona**: Ankit, a payroll executive, browsing openings on his phone during a commute.
**Goal**: Apply to one opening with minimal typing.
**Preconditions**: Tenant has at least one published job opening; apex `/careers`.
**Ideal path**: 4 — open careers, pick job, fill 4 fields, submit. Résumé upload would be step 5 if it existed.
**Alternate paths**: A job can also be reached from a marketing section link; no per-job URL is exposed, so the list is the only entry.

### Steps
1. Open `/careers` -> list of public openings (title, department, location, employment type).
2. Tap an opening -> detail panel with description, salary range, work mode.
3. Click "Apply" -> form with name, email, phone, source/summary.
4. Submit -> confirmation; the candidate appears in the tenant's Recruitment list as APPLIED.

### Variations
- No openings published: empty state on the careers page.
- Applying twice with the same email: accepted as a second candidate (no duplicate guard).

### Edge Cases
- No résumé/document upload exists on the apply form (spec expects resume storage).
- Phone with country code: accepted as free text.

---

## STORY-005: Visitor checks the jobs board before signing up

**Type**: short
**Topic**: public-site-and-signup
**Persona**: A candidate deciding whether the company is worth applying to.
**Goal**: See whether the company hires in their city.
**Preconditions**: Tenant published 3 openings in 2 cities.
**Ideal path**: 1 — one careers page with filters. There is no search/filter today, so scanning replaces filtering.
**Alternate paths**: None found.

### Steps
1. Open `/careers` -> all openings listed with location chips.
2. Scan for the city -> no filter control; the reader scans manually.

### Edge Cases
- Many openings: no pagination or search on the public list.

---

## STORY-006: Sales rep walks a demo account

**Type**: short
**Topic**: public-site-and-signup
**Persona**: An AE demoing to a prospect using the seeded tenant.
**Goal**: Log into a demo workspace without hunting for credentials.
**Preconditions**: Tenant login page rendered; demo credentials hint present.
**Ideal path**: 2 — read the on-screen demo credentials, sign in.
**Alternate paths**: The signup flow can also mint a fresh tenant, but that would not show seeded data.

### Steps
1. Open tenant `/login` -> email/password plus a "Demo credentials" helper block.
2. Paste the demo email/password -> login proceeds (MFA is off for the demo user).
3. Land on Dashboard -> seeded KPIs and activity.

### Edge Cases
- Demo tenant suspended: login shows an error toast; no explanation of tenant status.

---

## STORY-007: Owner returns to the site to read legal terms

**Type**: short
**Topic**: public-site-and-signup
**Persona**: Ravi, asked by legal to check the privacy terms before signing.
**Goal**: Read terms without losing the signup form.
**Preconditions**: Signup page half-filled.
**Ideal path**: 2 — open legal in a new tab, come back.
**Alternate paths**: Footer link only; no in-page modal, so the browser back button must be used if opened in the same tab.

### Steps
1. Click footer "Legal" -> legal page renders with static sections.
2. Use browser back -> returns to the previous surface (form state lost if it was a client-state-only step).

### Edge Cases
- Deep link to `/legal` on a tenant host: the router rewrites to `/app/legal` and the section falls through to NotFound with "Back to dashboard".
