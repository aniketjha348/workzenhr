# notifications — TS → Java port map

Java package: `com.workzenhr.notifications` (`api/`, `application/`, `domain/`, `infrastructure/`)
Stack: Java 25, Spring Boot 3.5.16, `jakarta.*`, Spring Data JPA, no Lombok. Service interfaces only — no impls in this wave.

## Source files

| TS source (`D:\hrms`) | Ported to |
|---|---|
| `src/modules/notifications/types.ts` (`NotificationDTO`) | `application/NotificationDTO.java` |
| `src/modules/notifications/index.ts` (Tier-1 contract re-export) | `application/NotificationDeliveryService.java` (contract only) |
| `src/modules/notifications/services/notification-delivery.server.ts` (`notifyPermissionHolders`, `notifyEmployeeUser`) | `application/NotificationDeliveryService.java` + `NotifyPermissionHoldersRequest`, `NotifyEmployeeUserRequest` |
| `src/modules/notifications/services/notification-jobs.server.ts` (`processNotificationJob`, `NotificationJob`, permission fan-out, muted filter, LEAVE email mirror) | **Not ported as code** — target for the future delivery impl/worker; see Risks/Cross-module TODOs |
| `src/modules/notifications/api/notifications/route.ts` (GET list) | `NotificationsController.listNotifications` |
| `src/modules/notifications/api/notifications/[id]/read/route.ts` (POST) | `NotificationsController.markAsRead` |
| `src/modules/notifications/api/notifications/read-all/route.ts` (POST) | `NotificationsController.markAllAsRead` |
| `src/modules/notifications/api/notifications/preferences/route.ts` (GET/PUT) | `NotificationsController.getPreferences` / `updatePreferences` |
| `src/modules/notifications/api/notifications/stream/route.ts` (GET SSE) | `NotificationsController.stream` — **stub only**, see Risks |
| `src/app/api/v1/tenant/notifications/{route,[id]/read,read-all,preferences,stream}` | Real public paths (thin stubs re-exporting the module routes above) |
| `src/modules/notifications/ui/NotificationBell.tsx`, `ui/NotificationsPage.tsx` | Call sites confirming query/mutation shapes (bell: `?limit=12`, EventSource `/stream`; inbox: `?page&pageSize&unreadOnly=true`, prefs GET/PUT) |
| `prisma/schema.prisma` models `Notification`, `NotificationPreference` | `domain/Notification.java`, `domain/NotificationPreference.java` |
| `src/infrastructure/queue/producers/notifications.producer.ts`, `queues/notifications.queue.ts`, `src/workers/notifications.worker.ts` | Queue/worker context for the future delivery impl — not in this module's imports |
| `src/infrastructure/realtime/realtime.server.ts`, `src/infrastructure/email/email.service.server.ts` | Realtime/email context — not ported, see Risks |

Note: there is **no** `repositories/` or `validators/` directory under
`src/modules/notifications/` in the source (only `api/`, `services/`, `ui/`,
`types.ts`, `index.ts`). Route logic is inline Prisma queries + zod schemas;
validation equivalents are the `@Min/@Max` bounds on the controller and the
`NotificationKind` allow-list.

## Models → entities

No `@@map` in `schema.prisma`, so snake_case tables/columns.

| Prisma model | Java entity | Table | Key mapping |
|---|---|---|---|
| `Notification` | `domain/Notification` | `notifications` | `id String @id @default(cuid())` → `String` + `@GeneratedValue(UUID)` (opaque id; see Uncertainties); `tenantId`, `userId` (TenantUser id, no FK in Prisma); `title`; `body String?` → `TEXT`; `kind String @default("INFO")` → plain `String` (free-form, prefs allow-list is separate); `link String?`; `readAt DateTime?`, `createdAt DateTime` → `Instant`; indexes `[tenantId,userId,readAt]`, `[tenantId,userId,createdAt desc]` → `@Index` |
| `NotificationPreference` | `domain/NotificationPreference` | `notification_preferences` | `id` as above; `tenantId`; `userId String @unique` → `unique=true`; `prefs String @default("{}")` → JSON text `TEXT`, default `"{}"`; `createdAt`, `updatedAt` → `Instant` with `@PrePersist/@PreUpdate`; index `[tenantId]` |

`domain/NotificationKind` (enum, not an entity field): the 9 preference kinds
`INFO, LEAVE, PAYROLL, RECRUITMENT, PERFORMANCE, SYSTEM, ANNOUNCEMENT, ATTENDANCE, DOCUMENT`
from the TS preferences route, for defaults/validation in the future impl.
`Notification.kind` stays a `String` because producers pass free-form kinds
and the Prisma column is a plain string with default `INFO`.

Repositories (`infrastructure/`): `NotificationRepository`
(`JpaRepository<Notification,String>`) with tenant+user list/count queries,
`findByIdAndTenantIdAndUserId`, and `@Modifying` bulk `markAsRead` /
`markAllAsRead` (impl needs a transaction); `NotificationPreferenceRepository`
with `findByTenantIdAndUserId`, `findByUserId`, `findByTenantIdAndUserIdIn`
(the muted-kind filter used by the TS job processor).

## Endpoints

Base path `/api/v1/tenant/notifications`. All return `ApiResponse<...>` from
`com.workzenhr.common`. Identity: TS uses `requireTenantContext()` (session);
this skeleton takes interim `X-Tenant-Id` / `X-User-Id` headers (not trusted
in production — swap for foundation session context when auth/tenant land).

| Method & path | TS route | Controller method | Service | Request / response |
|---|---|---|---|---|
| `GET /api/v1/tenant/notifications` | `api/notifications/route.ts` `GET` | `listNotifications` | `NotificationService.listNotifications` | Query `limit` 1–50, `page` ≥1, `pageSize` 1–100, `unreadOnly=true/false`. TS rule: paginated iff `page` or `unreadOnly` present → `ApiResponse<NotificationListResult{rows,unread,total,page,pageSize}>`; otherwise `{rows,unread}` (total/page/pageSize null). Sorted `createdAt desc`, scoped tenant+caller. Bell uses `?limit=12`; inbox uses page/pageSize/unreadOnly. |
| `POST /api/v1/tenant/notifications/{id}/read` | `[id]/read/route.ts` `POST` | `markAsRead` | `markAsRead` | `ApiResponse<MarkReadResult{ok}>`. Idempotent; another user's id → 404 in TS (impl: `BusinessException` as not-found — see TODOs). |
| `POST /api/v1/tenant/notifications/read-all` | `read-all/route.ts` `POST` | `markAllAsRead` | `markAllAsRead` | `ApiResponse<MarkAllReadResult{ok,updated}>` — marks caller's unread rows only. |
| `GET /api/v1/tenant/notifications/preferences` | `preferences/route.ts` `GET` | `getPreferences` | `getPreferences` | `ApiResponse<NotificationPreferenceResult{prefs,kinds}>` — stored JSON merged over all-enabled defaults for the 9 kinds, plus `DAILY_DIGEST` (default false, issue #117). |
| `PUT /api/v1/tenant/notifications/preferences` | `preferences/route.ts` `PUT` | `updatePreferences` | `updatePreferences` | Body `{prefs}` (`UpdateNotificationPreferencesRequest`); accepts the 9 kinds and `DAILY_DIGEST`, merges over stored prefs, create-or-update one row per user, returns merged prefs + kinds. |
| `GET /api/v1/tenant/notifications/stream` | `stream/route.ts` `GET` (SSE) | `stream` | — (none) | **Stub:** `ApiResponse<String>("SSE stream not yet implemented")` + TODO. Real endpoint is `text/event-stream`, not the envelope — return type changes in the realtime wave. |

DTOs (one public record per file, in `application/`): `NotificationDTO`
(mirrors TS DTO; `Instant` instants serialize as ISO strings under Boot's
Jackson defaults), `NotificationListResult`, `MarkReadResult`,
`MarkAllReadResult`, `NotificationPreferenceResult`,
`UpdateNotificationPreferencesRequest`, `NotifyPermissionHoldersRequest`,
`NotifyEmployeeUserRequest`.

## Services

Interfaces only — **no implementations, no queue/realtime/email code**.

- `application/NotificationService` — self-scoped inbox contract:
  `listNotifications`, `markAsRead`, `markAllAsRead`, `getPreferences`,
  `updatePreferences`. `tenantId`/`userId` are explicit parameters because
  TS derives them from the session; every impl query must scope by both.
- `application/NotificationDeliveryService` — Tier-1 producer contract porting
  `notification-delivery.server.ts` / `index.ts`:
  `notifyPermissionHolders(NotifyPermissionHoldersRequest)`,
  `notifyEmployeeUser(NotifyEmployeeUserRequest)`. Future producers (leave,
  approvals, expenses, attendance corrections, recruitment interviews,
  performance reviews, helpdesk, announcement fan-out, daily-ops jobs) must
  call this instead of writing rows directly. TS semantics the impl must keep:
  queued delivery with inline fallback, best-effort (never fails the
  triggering request), exclude the actor, preference-muted kinds filtered,
  persist-then-push.

## Cross-module TODOs

- **Identity/tenant/maintenance (foundation)**: replace `X-Tenant-Id`/`X-User-Id`
  headers with the auth/tenant session context; re-add `assertNotMaintenance`
  guard on POST/PUT routes; map "another user's notification" to the shared
  404/not-found handling (only `BusinessException(String)` exists in common today).
- **Permission resolution (auth)**: `permissionHolderUserIds` in
  `notification-jobs.server.ts` resolves OWNER wildcard, built-in roles and
  CUSTOM `TenantRole` grants over `TenantUser`. The delivery impl needs that
  from the auth module (or a common contract) — cannot import it here.
- **Employee → user lookup (employees/auth)**: `notifyEmployeeUser` finds the
  `TenantUser` by `employeeId` (+tenant, not deleted). Same contract problem.
- **Direct fan-out bypass**: announcements (`communications`) currently writes
  `Notification` rows directly via shared DB, bypassing preferences/realtime.
  Future impl should route it through `NotificationDeliveryService.notifyUsers`-style
  fan-out — that TS pattern has no delivery-contract equivalent yet, so it is
  deliberately not invented here.
- **Queue/worker (infrastructure/worker)**: BullMQ producer
  (`enqueueNotification`, inline fallback, post-response `after()`) and
  `processNotificationJob` processor (permission-holders vs employee-user,
  `createMany`, muted filter) need a Java queue port; `processNotificationJob`
  was intentionally not exported in the TS Tier-1 surface and is not on the
  Java interface yet.
- **Platform settings (platformadmin)**: LEAVE email mirror is gated by
  `notifications.leaveEmails` platform settings.
- **Error envelope status codes**: TS `ApiError(404)` etc. have no Java
  equivalent contract yet; unknown-id handling is an impl-wave decision.

## Risks

- **Realtime/SSE**: TS `stream/route.ts` + `realtime.server.ts` = in-process
  registry keyed `tenantId:userId`, auth before open, `subscribed` event,
  10-min lifetime, 25s `:ping` heartbeat, cap 10 streams/user, push after
  persist (DB is source of truth, bell refetches on reconnect/focus/poll).
  Java port needs an SSE mechanism (e.g. `SseEmitter`), per-user stream
  registry, and — for multi-instance — Redis pub/sub bridging (TS registry
  is per-process; replica A pushes never reach replica B sockets, poll
  converges). The stub `ApiResponse<String>` will be replaced, breaking the
  envelope for this one route by design. `EventSource` on the frontend
  requires cookie auth on the stream URL.
- **Email delivery**: v1 TS behaviour — only `LEAVE` permission-holder jobs
  mirror to email, only when SMTP configured **and** `leaveEmails` toggle on;
  plain-text `title`/`body+link`, one mail per recipient via `TenantUser.email`,
  never throws (rows already committed). `employee-user` branch sends no
  email in v1; `payrollEmails`/`weeklyDigest` settings exist but have no
  notification-job sending path in the read sources. Java impl needs an
  SMTP port + settings access; keep it best-effort and after persist.
- **Preferences are queue-only**: direct `db.notification` writes bypass
  muting by design in TS; only the job processor applies
  `filterMutedUsers` (default kind `INFO` for permission-holders, `SYSTEM`
  for employee-user). Also, malformed prefs JSON is treated as allow-all.
- **Pagination shape duality**: one `NotificationListResult` record carries
  both TS shapes with nullable `total/page/pageSize`; JSON nulls will be
  serialized unless a `@JsonInclude` policy is added in the impl/docs wave.
- **ID format**: Prisma ids are `cuid()` strings; Java entities use
  `@GeneratedValue(UUID)` into the same `String` column type. Ids stay
  opaque strings for the frontend, but newly generated ids are UUIDs, not
  cuids — confirm acceptable before the impl wave writes rows.

## Webhook outbox delivery (OPS-01)

The webhook outbox (`webhook.Subscription/Delivery`, V12) is delivered by
`webhook.infrastructure.WebhookDeliveryWorkerJob` (a `WorkerJobPort`):
per-tenant fan-out through `TenantDirectoryPort`, bounded batch each, failures
isolated per tenant. Triggers are deliberately redundant and idempotent:
daily-ops every day at 02:00, the durable queue by job name
(`webhook-delivery`), and `WebhookDeliveryScheduler` every minute by default
(`workzenhr.webhook.delivery.cron`, `...scheduler-enabled=false` to disable).

- **Duplicate/concurrent safety:** `WebhookDeliveryClaimer` leases a due row
  with one conditional `UPDATE ... WHERE status='PENDING' AND next_attempt_at
  <= now` in a `REQUIRES_NEW` transaction committed before the HTTP call. A
  second worker (same node or replica) updates 0 rows and skips. A crashed
  worker's lease (`next_attempt_at + 5m`) expires and the row retries:
  at-least-once delivery, receivers dedupe on the delivery id header.
- **Backoff/terminal state:** attempts cap 5, exponential backoff
  (2/4/8/16m), terminal `FAILED` on budget exhaustion, inactive subscription,
  or exhausted pre-existing budget. `SUCCEEDED` only on a 2xx receiver answer.
- **Recovery/visibility:** `POST .../webhooks/{id}/deliveries/{deliveryId}/retry`
  re-queues one terminal `FAILED` row with a fresh budget (409 if not FAILED
  or subscription inactive; 404 for foreign tenant/subscription).
  `GET .../webhooks/deliveries/health` returns per-state counts plus the oldest
  due row's creation time for backlog alerting; the worker logs at WARN when a
  pass has retries, terminal failures, or a failed tenant.
- **SSRF:** target URLs are validated at creation AND re-validated before
  every POST (https must resolve only to public addresses; http only for
  loopback). Residual DNS-rebinding risk remains (JDK `HttpClient`
  re-resolves; the validated IP cannot be pinned while keeping hostname TLS).

## Uncertainties

- `X-Tenant-Id`/`X-User-Id` header names are an interim skeleton choice (no
  foundation context types exist yet in `common`); final wiring may change
  controller signatures.
- Whether list DTO instants should be `Instant` (chosen) or pre-formatted
  ISO `String` like TS `NotificationDTO`; `Instant` chosen as idiomatic,
  Boot Jackson emits ISO-8601 strings by default.
- Not-found semantics for `[id]/read` (404 vs `BusinessException`) and
  validation error shape for bad `limit/page/pageSize/unreadOnly`/unknown
  prefs kinds are deferred to the impl + common error-handling wave.
- `updated` count type (`long`) vs Prisma int count — cosmetic.
