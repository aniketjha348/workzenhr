# QA-01 acceptance coverage (2026-12-19)

Acceptance-test slice for QA-01 of [#80](https://github.com/aniketjha348/workzenhr/issues/80).
The suite is `backend/src/test/java/com/workzenhr/integration/HrWorkflowAcceptanceIntegrationTest.java`:
five DB-backed journeys driven through the real services, repositories and
transactions against a Flyway-migrated PostgreSQL, applying the tenant role
matrix through `TenantPermissions` (the same resolution a session uses).

## Running it

```bash
docker run -d --rm --name workzenhr-it-db \
  -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5547:5432 postgres:16-alpine
export WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr
export WORKZENHR_VERIFY_DB_USERNAME=postgres
export WORKZENHR_VERIFY_DB_PASSWORD=verify
cd backend && ./mvnw -B -ntp test -Dtest=HrWorkflowAcceptanceIntegrationTest
```

Without `WORKZENHR_VERIFY_DB_URL` the class is skipped (the default DB-free
suite stays green). Each run uses fresh tenant ids, so it is residue-tolerant
on a reused database; append-only rows (leave ledger, tenant audit log) are
left behind exactly like `LifecycleFlowIntegrationTest`.

## Covered journeys

| Journey | What the test proves | Roles exercised |
| --- | --- | --- |
| Leave request → reservation → multi-level approval → ledger → attendance | Create reserves `pending` and writes a `REQUESTED` ledger row; a two-level chain keeps the request `PENDING` after level one (`nextLevel=2`) and finalises at level two (`pending→used`, `APPROVED` ledger pair, `ON_LEAVE` attendance rows, decision notification); rejection and requester cancellation release `pending` with `REJECTED`/`CANCELLED` ledger rows and close chain steps; self-approval, missing permission, non-HR role, `HR_EXECUTIVE`, `CUSTOM`-with-`leave:approve` and cross-tenant decisions are refused; list scopes `all`/`mine` follow `leave:read_all` | OWNER, HR_ADMIN, DEPT_MANAGER, EMPLOYEE, CUSTOM, HR_EXECUTIVE |
| Expense draft → submit → approve → reimburse | Owner creates/submits; owner and `*`/read-all/approver roles can read, a peer gets 403; self-approval is `SELF_APPROVAL`; a peer without `expenses:approve` cannot decide; DEPT_MANAGER approves; HR_ADMIN reimburses (`reimbursedAt` stamped); tenant B reads/writes are 404 and the row is unchanged; `all` scope and workspace stats only for read-all/approve, peer `all` falls back to own rows; only the owner submits, submitted claims cannot be deleted | OWNER, HR_ADMIN, DEPT_MANAGER, EMPLOYEE |
| WFH policy → request → monthly cap → approval → notification | HR_ADMIN saves the policy; create counts working days, notifies and reserves the month; the cap counts `PENDING` and `APPROVED` days; cancellation releases; self-approval and a plain employee are refused; DEPT_MANAGER approves directly; a `CUSTOM` role holding `attendance:approve_wfh` also decides; cross-tenant decision is 404 with the row unchanged; `all` list needs read-all/approve; a disabled policy blocks new requests | HR_ADMIN, DEPT_MANAGER, EMPLOYEE, CUSTOM |
| Missed punch → correction → approval | The employee corrects their own record (`correction_status=PENDING`); one pending correction per record; a peer cannot correct it; tenant B cannot review it; self-review is refused; approval applies the punch and recomputes status/worked/overtime; rejection leaves the punch untouched; list scope follows `attendance:read_all` | HR_ADMIN, EMPLOYEE |
| Announcements and polls, ALL vs DEPARTMENT | ALL is visible to every department (and to users without one) and is stored with `departmentId=null`; DEPARTMENT only to the target department; acknowledgements are idempotent and visibility-checked; pin/delete is author-or-`announcements:write`; poll votes are an upsert (one row, changed option), cross-department voting is 403 and a closed poll is 409; duplicate poll options are rejected; tenant B sees none of it | HR_ADMIN, EMPLOYEE (two departments + unlinked) |

## Role matrix evidence

| Role | Where it is exercised |
| --- | --- |
| OWNER (`*` wildcard) | Leave level-two approval; expense read-all through the wildcard |
| HR_ADMIN | Leave level-one approval; expense reimburse; WFH policy and review; correction review |
| HR_MANAGER | Same permission set as HR_ADMIN in `TenantPermissions`; no separate journey yet |
| HR_EXECUTIVE | Resolves to the EMPLOYEE permission set (unknown role code) and is refused leave approval |
| DEPT_MANAGER | Refused direct leave approval (HR/OWNER gate); approves expenses; approves WFH |
| EMPLOYEE | Leave request/cancel, expense create/submit, WFH request/cancel, correction create, ack/vote |
| CUSTOM | Granted `leave:approve` still refused leave approval; granted `attendance:approve_wfh` approves WFH |

Cross-tenant attempts are made directly against the service layer for leave,
expenses, WFH and attendance corrections, and through list/read APIs for
announcements and polls; every one is refused and the foreign row is asserted
unchanged afterwards.

## Not covered yet (honest limits)

These are the remaining #80 journeys. They are not faked here; each needs
fixtures or a product surface this slice does not have.

1. **Employee join → documents → login provisioning → onboarding → probation
   → confirmation → exit/reinstatement.** Probation confirmation and exit
   initiate/preview/settle/cancel are already covered by
   `LifecycleFlowIntegrationTest`; the join/onboarding/login-provisioning half
   would need the tenant-provisioning and onboarding services seeded end to
   end.
2. **Attendance punch → correction → approval → payroll attendance feed.**
   The punch and correction half is covered above; the payroll attendance
   feed (LOP) runs inside payroll computation and needs a full salary
   structure/rule setup. `PayrollRunComputeAssembler` LOP mapping is covered by
   payroll unit tests.
3. **Leave → payroll LOP.** Leave approval marking attendance is covered; the
   payroll LOP export is not.
4. **WFH → attendance/payroll.** WFH approval currently only updates the
   request, audit and notifications: it does not write attendance rows or feed
   payroll, so there is no attendance half to assert.
5. **Payroll run → validation → submit → maker-checker → payment → lock/reversal
   → payslip/statutory exports.** Run lifecycle and paid marking are covered by
   `TenantScopedFlowsIntegrationTest`; the full maker-checker + exports
   journey is not.
6. **Recruitment candidate → interview → hire → employee creation.** Needs
   recruitment plus employee-provisioning fixtures.
7. **Document upload → visibility → download → access log → deletion.** Needs
   the local storage driver and multipart fixtures; existing document tests are
   unit-level.
8. **Subscription signup → verification → entitlement → seat limit →
   payment/renewal/failure recovery.** Pieces are covered by billing unit tests
   and the console recovery UI; the end-to-end journey needs gateway test
   doubles and plan/subscription fixtures.

## Gaps observed while writing the suite

- `HR_EXECUTIVE` is not a role code in `TenantPermissions`; it silently
  resolves to the EMPLOYEE set.
- Direct leave approval (no approval chain) requires an HR/OWNER role even when
  the actor holds `leave:approve`; managers and custom roles are only served by
  a configured approval chain.
- `approval_workflow.module`/`approval_step.module` in the database still only
  allow `LEAVE, ATTENDANCE_CORRECTION, EXPENSE, LETTER, EXIT`, while the Java
  `ApprovalModule` enum and workflow service also accept `WFH` and
  `EMPLOYEE_PROFILE`. Persisting a WFH or profile-change workflow would hit the
  check constraint, so those chains cannot be configured yet.
- Announcement create, poll lifecycle (`close/reopen/delete`) and attendance
  correction review rely on the HTTP route gates for permission checks; their
  services only enforce visibility, ownership and self-review rules.
