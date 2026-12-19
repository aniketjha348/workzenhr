# Communications module — TS → Java port map

Aggregates: **Announcements** (with acknowledgements, read receipts, attachments,
comments/reactions and custom audiences), **Polls** (with options and votes),
**Surveys/eNPS** (questions, anonymous responses, thresholded results) and
**Helpdesk tickets**. Java root: `backend/src/main/java/com/workzenhr/communications`
(`api/`, `application/`, `domain/`, `infrastructure/`). Service interfaces in
`application/` are implemented by `*ServiceImpl` classes; engagement depth (#117)
is documented at the end of this file.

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

## Engagement depth (#117)

The issue #117 slice deepens the existing communications surfaces instead of
adding another module. Migration `V69__engagement_depth.sql` is additive.

### Announcements

| Surface | Storage | Endpoints |
|---|---|---|
| Read receipts (distinct from acks) | `announcement_reads` (unique announcement+user) | `POST /announcements/{id}/read` → `{readCount}`; ack also records a read |
| Attachments | `announcement_attachments` metadata + bytes in `ObjectStoragePort` | `POST /announcements/{id}/attachments` (multipart, 5 MB), `GET .../{attachmentId}` (streams), `DELETE .../{attachmentId}` |
| Comments + moderation | `announcement_comments.hidden` | `GET/POST /announcements/{id}/comments`, `PATCH .../comments/{commentId} {hidden}` |
| Reactions | `announcement_reactions` (unique announcement+user+emoji; 👍 🎉 ❤️) | `POST /announcements/{id}/reactions {emoji}` → summary |
| Scheduling | `announcements.scheduled_at` | `POST`/`PATCH` accept `scheduledAt`; future rows stay out of the member feed until due |

Read/ack counts (and the caller's own flags) are part of `AnnouncementDTO`; the
card shows `read · acknowledged` to managers. Attachments use the foundation
`ObjectStoragePort`, whose adapter is documents-owned, so no business module
import is added. Scheduled announcements do **not** fan out notifications yet
(the publish worker is a follow-up) and DEPARTMENT/CUSTOM fan-out still
reports 0 recipients honestly (no user-to-audience mapping exists).

### Shared custom audience

`audience_targets` is one table for every aggregate (`owner_type` =
`ANNOUNCEMENT | POLL`), with `target_type` = `DEPARTMENT | LOCATION |
DESIGNATION` and `target_id` pointing at an employees-owned org row (no
cross-module FK). Announcements and polls accept `audience: "CUSTOM"` plus
`audienceTargets: [{targetType, targetId}]` (max 20, de-duplicated). Visibility
matches when the caller's own org dimensions intersect the targets; those
facts come from `EmployeeDirectoryPort.audienceFacts` (adapter in employees).
The frontend control is `communications/ui/AudiencePicker`, reused by the
announcement composer and poll dialog.

### Surveys / eNPS

Surveys live in the communications module (`SurveyService`, `SurveyController`,
`/api/v1/tenant/surveys`) and keep polls lightweight:

- Tables: `surveys`, `survey_questions`, `survey_options`, `survey_responses`
  (unique survey+user), `survey_answers` (numeric / text / comma-separated
  option ids).
- Question types: `NPS` (0-10), `RATING` (configurable 0-10), `TEXT`,
  `SINGLE_CHOICE`, `MULTI_CHOICE`. An eNPS survey created without questions
  gets the standard 0-10 likelihood question.
- One response per member; the user id is stored only to enforce that and is
  never read back into any DTO.
- Results (`GET /surveys/{id}/results`, `surveys:manage`) are suppressed while
  an anonymous survey is below its `anonymityThreshold`: only the response count
  and threshold are returned. Above it, the API returns the eNPS score
  (promoters 9-10 minus detractors 0-6, as a percentage), the 0-10
  distribution and per-question aggregates.
- Permissions: `surveys:respond` (all default roles) and `surveys:manage`
  (HR admin/manager).

### Employee feed, greeting cards and engagement settings (V70)

Migration `V70__engagement_feed.sql` is additive and adds three tenant-scoped
RLS tables: `feed_posts`, `feed_post_reactions` and `engagement_settings`.

- **Team feed** (`GET /api/v1/tenant/feed`, `/app/feed`): one home surface with
  tenant-scoped social posts, emoji reactions (👍 🎉 ❤️, one per user/emoji),
  pinned announcements (reusing `AnnouncementService` visibility) and greeting
  cards. Viewing, posting and reacting use `announcements:read`; deleting is
  author-or-`announcements:write` (moderation). Posts are soft-deleted.
- **Birthday and anniversary cards**: `EmployeeDirectoryPort.upcomingGreetings`
  computes the next 14 days of birthdays and work anniversaries from employee
  dates (exited and deleted employees excluded) inside the employees-owned
  adapter. The feed limits the card list to 12 and sorts by date.
- **Configurable per tenant**: `engagement_settings.greetings_enabled`
  (default true). HR holders of `announcements:write` toggle it from the feed
  or `PATCH /api/v1/tenant/feed/settings { greetingsEnabled }`.
- **Notification digest preference**: the per-user preference key
  `DAILY_DIGEST` (default false) is stored in the existing
  `notification_preferences.prefs` map and exposed on the Notifications page.
  It records the choice for a future daily summary email; no mail worker is
  shipped yet.
- **Navigation**: the sidebar `People & Culture` group already holds Team
  feed, Announcements, Polls and Surveys; the former seven-item `Workspace`
  grab bag was split into People-adjacent and Workplace groups (commit for
  #117).

### Remaining follow-ups (outside the #117 checklist)

- Scheduled-announcement publish worker and custom-audience notification
  fan-out (scheduled rows currently stay out of the feed until due; there is
  no background publish notification job).
- Email delivery for announcements and the daily digest worker (preferences
  are stored but no sender ships in-tree).

