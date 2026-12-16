# Communications module — TS → Java port map

Aggregates: **Announcements** (with acknowledgements), **Polls** (with options and votes),
**Helpdesk tickets**. Java root: `backend/src/main/java/com/workzenhr/communications`
(`api/`, `application/`, `domain/`, `infrastructure/`). No service implementations yet —
`application/*Service` are interfaces only, per the port brief.

## Source files

### TS module `D:\hrms\src\modules\communications\`
| Area | Files |
|---|---|
| Types | `types.ts` (`AnnouncementDTO`, `TicketDTO`, `PollDTO`, `PollOptionDTO`), `index.ts` |
| API routes | `api/announcements/route.ts`, `api/announcements/[id]/route.ts`, `api/announcements/[id]/ack/route.ts`, `api/polls/route.ts`, `api/polls/[id]/route.ts`, `api/polls/[id]/vote/route.ts`, `api/helpdesk/route.ts`, `api/helpdesk/[id]/route.ts` |
| Real app routes (thin stubs re-exporting the module routes) | `src/app/api/v1/tenant/announcements/**`, `src/app/api/v1/tenant/polls/**`, `src/app/api/v1/tenant/helpdesk/**` |
| Services | `services/announcement.service.server.ts`, `services/poll.service.server.ts` + `poll-query.service.server.ts`, `poll-lifecycle.service.server.ts`, `poll-vote.service.server.ts`, `poll-dto.server.ts`, `services/helpdesk.service.server.ts` + `helpdesk-query.service.server.ts`, `helpdesk-create.service.server.ts`, `helpdesk-lifecycle.service.server.ts`, `helpdesk-dto.server.ts` |
| Repositories | `repositories/announcement.repository.server.ts`, `repositories/poll.repository.server.ts`, `repositories/helpdesk.repository.server.ts` |
| Validators | `validators/announcement.schema.ts`, `validators/poll.schema.ts`, `validators/helpdesk.schema.ts` |
| UI call sites (checked) | `ui/AnnouncementsPage.tsx`, `ui/AnnouncementComposer.tsx`, `ui/AnnouncementCard.tsx`, `ui/PollsPage.tsx`, `ui/NewPollDialog.tsx`, `ui/PollCard.tsx`, `ui/HelpdeskPage.tsx`, `ui/HelpdeskTicketsTab.tsx`, `ui/NewTicketDialog.tsx`, `ui/TicketDetailDialog.tsx`, `ui/ResolveTicketDialog.tsx`, `ui/AssignTicketDialog.tsx`, `ui/helpdesk-shared.ts` (`HELPDESK_URL`) |
| Prisma models | `D:\hrms\prisma\schema.prisma`: `Announcement` (~L1332), `AnnouncementAck` (~L1353), `Ticket` (~L579), `Poll` (~L604), `PollOption` (~L625), `PollVote` (~L638) |

### Java files written
- `domain/`: `Announcement`, `AnnouncementAck`, `Poll`, `PollOption`, `PollVote`, `HelpdeskTicket`
- `infrastructure/`: `AnnouncementRepository`, `AnnouncementAckRepository`, `PollRepository`,
  `PollOptionRepository`, `PollVoteRepository`, `HelpdeskTicketRepository`
- `application/`: `AnnouncementService`, `PollService`, `HelpdeskTicketService`;
  actor contexts `AnnouncementActorContext`, `PollActorContext`, `HelpdeskActorContext`;
  requests `CreateAnnouncementRequest`, `PatchAnnouncementRequest`, `CreatePollRequest`,
  `PatchPollRequest`, `VotePollRequest`, `CreateHelpdeskTicketRequest`, `HelpdeskActionRequest`;
  responses `AnnouncementDTO`, `AnnouncementListResponse`, `AnnouncementCreateResponse`,
  `AnnouncementPatchResponse`, `AckResponse`, `DeleteResponse`, `PollDTO`, `PollOptionDTO`,
  `PollListResponse`, `PollResponse`, `TicketDTO`, `TicketStats`, `TicketListResponse`, `TicketResponse`
- `api/`: `AnnouncementController`, `PollController`, `HelpdeskController`

## Models → entities

Prisma has **no `@@map`**, so tables are named in snake_case here per the brief
(`announcements`, `announcement_acks`, `polls`, `poll_options`, `poll_votes`, `tickets`).
All ids are Prisma `cuid()` strings → Java `String` with
`@GeneratedValue(strategy = GenerationType.UUID)` (see Risks). All entities carry `tenant_id`.
Enum-like Prisma `String` columns stay `String` (no `@Enumerated`): audience `ALL|DEPARTMENT`,
announcement priority `NORMAL|HIGH|URGENT`, poll status `OPEN|CLOSED`, ticket category
`GENERAL|PAYROLL|LEAVE|IT|HR_POLICY|FACILITIES`, ticket priority `LOW|NORMAL|HIGH`,
ticket status `OPEN|IN_PROGRESS|RESOLVED|CLOSED`. `DateTime` → `Instant`; `Announcement.expiresAt`
stays `String` (YYYY-MM-DD) exactly as in Prisma.

| Prisma model | Java entity | Table | Notes |
|---|---|---|---|
| `Announcement` | `domain/Announcement` | `announcements` | index `(tenant_id, published_at)`; soft delete `deleted_at`; `publishedBy` is the publisher email |
| `AnnouncementAck` | `domain/AnnouncementAck` | `announcement_acks` | unique `(announcement_id, user_id)`; index `(tenant_id, announcement_id)` |
| `Poll` | `domain/Poll` | `polls` | index `(tenant_id, status, created_at)`; soft delete `deleted_at` |
| `PollOption` | `domain/PollOption` | `poll_options` | index `(tenant_id, poll_id)`; ordered by `position` |
| `PollVote` | `domain/PollVote` | `poll_votes` | unique `(poll_id, user_id)` — one vote per user; index `(tenant_id, poll_id)` |
| `Ticket` | `domain/HelpdeskTicket` | `tickets` | unique `(tenant_id, code)`; indexes `(tenant_id, status, created_at)`, `(tenant_id, requester_employee_id)`, `(tenant_id, assignee_user_id, status)`; **no** soft delete in Prisma. `requesterEmployeeId` is a plain column (see Cross-module TODOs) |

Relationships are flat FK id columns, no JPA associations (Prisma cascades/relations are
doc-level only here): `PollOption.pollId`, `PollVote.pollId/optionId`,
`AnnouncementAck.announcementId`, `HelpdeskTicket.requesterEmployeeId/assigneeUserId`.

## Endpoints

All return `ApiResponse<...>` (`com.workzenhr.common`) and delegate to the service interfaces.
TS permission/maintenance gates are noted per row and are TODOs (no auth module exists yet).

| Verb & path | TS handler | Java controller method | Permission (TS) | Returns (`ApiResponse<...>`) |
|---|---|---|---|---|
| `GET /api/v1/tenant/announcements?page&pageSize` | `api/announcements/route.ts` GET | `AnnouncementController.listAnnouncements` | tenant context | `AnnouncementListResponse {rows,total,page,pageSize}` |
| `POST /api/v1/tenant/announcements` | `api/announcements/route.ts` POST (201) | `AnnouncementController.createAnnouncement` | `announcements:write` | `AnnouncementCreateResponse {announcement,notified}` |
| `PATCH /api/v1/tenant/announcements/{id}` | `api/announcements/[id]/route.ts` PATCH | `AnnouncementController.patchAnnouncement` | author or `announcements:write` (service) | `AnnouncementPatchResponse {announcement}` |
| `DELETE /api/v1/tenant/announcements/{id}` | `api/announcements/[id]/route.ts` DELETE | `AnnouncementController.deleteAnnouncement` | author or `announcements:write` (service) | `DeleteResponse {ok}` |
| `POST /api/v1/tenant/announcements/{id}/ack` | `api/announcements/[id]/ack/route.ts` POST | `AnnouncementController.ackAnnouncement` | any member who can see it | `AckResponse {ackCount}` |
| `GET /api/v1/tenant/polls` | `api/polls/route.ts` GET | `PollController.listPolls` | `polls:vote` | `PollListResponse {polls}` |
| `POST /api/v1/tenant/polls` | `api/polls/route.ts` POST (201) | `PollController.createPoll` | `polls:manage` | `PollResponse {poll}` |
| `PATCH /api/v1/tenant/polls/{id}` `{action: close\|reopen}` | `api/polls/[id]/route.ts` PATCH | `PollController.patchPoll` | `polls:manage` | `PollResponse {poll}` |
| `DELETE /api/v1/tenant/polls/{id}` | `api/polls/[id]/route.ts` DELETE | `PollController.deletePoll` | `polls:manage` | `DeleteResponse {ok}` |
| `POST /api/v1/tenant/polls/{id}/vote` `{optionId}` | `api/polls/[id]/vote/route.ts` POST | `PollController.votePoll` | `polls:vote` | `PollResponse {poll}` |
| `GET /api/v1/tenant/helpdesk?scope&status&page&pageSize` | `api/helpdesk/route.ts` GET | `HelpdeskController.listHelpdeskTickets` | `helpdesk:request` or `helpdesk:manage`; `scope=all` needs manage | `TicketListResponse {rows,total,page,pageSize,stats}` |
| `POST /api/v1/tenant/helpdesk` | `api/helpdesk/route.ts` POST (201) | `HelpdeskController.createHelpdeskTicket` | `helpdesk:request` + employee profile | `TicketResponse {ticket}` |
| `PATCH /api/v1/tenant/helpdesk/{id}` `{action: assign\|start\|resolve\|close\|reopen}` | `api/helpdesk/[id]/route.ts` PATCH | `HelpdeskController.patchHelpdeskTicket` | `assign`→`helpdesk:manage`, else `helpdesk:request` (service adds assignee/requester rules) | `TicketResponse {ticket}` |

## Services

Interfaces only (no implementations, per brief). Signatures mirror the TS service functions;
actor contexts mirror the TS `*ActorContext` objects verbatim.

- `AnnouncementService` ← `services/announcement.service.server.ts`:
  `listAnnouncements(ctx, page, pageSize)` (defaults 1/15; ack stats + publisher names),
  `createAnnouncement(ctx, req)` (fan-out notifications excluding publisher + DISABLED users),
  `patchAnnouncement(ctx, id, req)` (pin/unpin only), `deleteAnnouncement(ctx, id)` (soft delete),
  `ackAnnouncement(ctx, id)` (idempotent, no audit). Repositories:
  `AnnouncementRepository.findVisibleAnnouncements` / `findByIdAndTenantIdAndDeletedAtIsNull`,
  `AnnouncementAckRepository` (count/find/exists).
- `PollService` ← `poll.service.server.ts` (+ query/lifecycle/vote splits):
  `listPolls(ctx)` (visible, max 50, live counts, caller's own vote; department names resolved),
  `createPoll(ctx, req)` (poll + options atomically), `patchPoll(ctx, id, req)`
  (close/reopen; reopening clears an elapsed `closesAt`),
  `deletePoll(ctx, id)` (soft delete, votes retained), `votePoll(ctx, id, req)`
  (visible + OPEN + not past `closesAt`; upsert on `(pollId, userId)` — re-vote changes the vote;
  anonymous-safe audit carries only `pollId`). Repositories: `PollRepository.findVisiblePolls`,
  `PollOptionRepository.findByTenantIdAndPollIdOrderByPositionAsc`,
  `PollVoteRepository` (group counts by option, find-by-poll-and-user).
- `HelpdeskTicketService` ← `helpdesk.service.server.ts` (+ query/create/lifecycle splits):
  `listHelpdeskTickets(ctx, scope, status, page, pageSize)` (defaults 1/20; stats
  open/inProgress/resolvedThisMonth/unassigned; `all` without manage silently falls back to mine),
  `createHelpdeskTicket(ctx, req)` (per-tenant `code` = max+1 in the create transaction, status OPEN,
  notifies `helpdesk:manage` holders), `patchHelpdeskTicket(ctx, id, req)` (state machine:
  assign OPEN/IN_PROGRESS only; start OPEN→IN_PROGRESS; resolve OPEN/IN_PROGRESS→RESOLVED with
  resolution note; close any-but-CLOSED→CLOSED; reopen requester-only RESOLVED/CLOSED→OPEN clearing
  resolution; illegal transitions are 409 in TS → `BusinessException` in Java).
  Repository: `HelpdeskTicketRepository` (tenant-scoped find, top code, scoped pages, stats counts).
- DTO mappers in TS (`helpdesk-dto.server.ts`, `poll-dto.server.ts`, inline `announcementDTO`)
  have no Java counterpart yet — they belong to the future service implementations
  (requester name/code, publisher name, department name are cross-module lookups).

Validation: request records carry `jakarta.validation` constraints mirroring the zod schemas
(lengths, enums via `@Pattern`). Zod cross-field refinements (DEPARTMENT⇒departmentId, unique poll
options, `closesAt` within 30 days, per-action helpdesk fields) have no bean-validation equivalent
chosen here and remain service-layer rules, as in TS.

## Cross-module TODOs

- **auth / tenant (foundation, not yet built):** replace the placeholder `X-Tenant-Id` /
  `X-Actor-*` / `X-Permissions` headers in the controllers with the session tenant context
  (`requireTenantContext`), and enforce the TS permission/maintenance gates
  (`announcements:write`, `polls:vote`, `polls:manage`, `helpdesk:request`, `helpdesk:manage`,
  `assertNotMaintenance`). Never trust the placeholder headers in production.
- **employees / tenantworkspace:** `TicketDTO.requesterName` / `requesterCode` come from the
  `Employee` relation; publisher display names come from `TenantUser`→`Employee`;
  `HelpdeskTicket.requesterEmployeeId` and `assigneeUserId` are plain ids here (no
  cross-module entity import, per the boundary rule).
- **organization:** department existence checks and `PollDTO.departmentName` /
  department-targeted visibility originate from `Department` lookups in the TS services.
- **notifications:** announcement publish fan-out, helpdesk create/assign/resolve/close/reopen
  notifications (`notifyPermissionHolders` / `notifyEmployeeUser`) belong to the notifications
  module; the future service implementations will emit them through that boundary.
- **audit:** TS `writeTenantAudit` calls (`announcement.created`, `announcements.updated`,
  `announcement.deleted`, `polls.*`, `helpdesk.*`) need the audit/platform facility; ack has
  intentionally no audit. Poll vote audit must stay anonymous-safe (pollId only).
- **RLS / transactions:** TS uses `withRlsTransaction` for poll create/delete and ticket code
  allocation. The Java port needs the equivalent tenant transaction/RLS wiring from the
  tenant/infrastructure foundation; ticket `code` allocation must stay race-safe
  (unique `(tenant_id, code)` backstop exists).
- **error mapping:** TS `ApiError` statuses (403/404/409/422) map to `BusinessException` plus a
  future global handler; the shared kernel currently only defines the message-carrying exception.

## Risks

- **Cuid vs UUID ids:** Prisma ids are `cuid()` strings. Entities use `String` +
  `@GeneratedValue(UUID)`, so Hibernate-generated ids are UUID-shaped, not cuids. Existing rows
  keep their cuid ids (assigned ids still persist); id format must not be assumed by clients.
- **Table naming:** Prisma schema has no `@@map`; snake_case table names are this port's
  convention. If the real PostgreSQL schema keeps Prisma's default quoted PascalCase table
  names (`"Announcement"`, `"Ticket"`, …), `@Table` names and column quoting must be reconciled
  before enabling schema generation/migrations against an existing database.
- **No JPA associations:** options/votes/acks/requester are flat ids. Referential integrity,
  Prisma's `onDelete: Cascade` for `PollOption`, and lazy-loading behaviour are not reproduced;
  the future implementations own join/assembly logic (TS already loads options explicitly).
- **Timestamps:** `createdAt/updatedAt/publishedAt` are plain `Instant` columns with no
  lifecycle callbacks in this skeleton; implementations must set them (or auditing must be
  added globally). `Announcement.expiresAt` is a date *string* in Prisma — visibility queries
  in TS do not filter expired announcements in the repository; expiry handling lives in the
  service/UI layer and must be ported carefully.
- **Visibility duplication:** the ALL-or-own-DEPARTMENT rule is duplicated in JPQL
  (`findVisibleAnnouncements`, `findVisiblePolls`) and again in service-level ack/vote checks
  (TS does the same). Keep both in sync when visibility rules change.
- **Ticket code race:** `max(code)+1` allocation (TS approach) can collide under concurrency;
  the unique constraint makes collisions fail loudly rather than silently — retry/sequence
  strategy is an implementation TODO.
- **Placeholder actor headers** (above) are a security risk if deployed as-is.
- **`columnDefinition = "TEXT"`** on body/description/resolution assumes a PostgreSQL-compatible
  dialect for schema generation; harmless when the schema is managed by migrations.
