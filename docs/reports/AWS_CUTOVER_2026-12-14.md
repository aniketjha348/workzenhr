# AWS Cutover Report — 2026-12-14

**What happened:** The running WorkZenHR app in the `workzenhr` GitHub org (NestJS
core-server + Vite web on Cloudflare Pages) was replaced by this repo's Spring Boot
backend and Next.js frontend, reusing the existing AWS infrastructure and credentials.
No data migration was needed (no users/clients existed).

**Design:** `docs/superpowers/specs/2026-12-14-aws-cutover-design.md`
**Plan:** `docs/superpowers/plans/2026-12-14-aws-cutover.md`

## Deployed artifacts

| Thing | Value |
|---|---|
| Backend image | `040356032709.dkr.ecr.ap-south-1.amazonaws.com/workzenhr/core:java-2026-12-14-1` |
| Frontend image | `040356032709.dkr.ecr.ap-south-1.amazonaws.com/workzenhr/web:java-2026-12-14-1` |
| Backend service | `workzenhr-core-java`, taskdef `workzenhr-core:50`, TG `workzenhr-core-java-tg` (health `:8081/actuator/health/readiness`) |
| Frontend service | `workzenhr-web`, taskdef `workzenhr-web:1`, TG `workzenhr-web-tg` (`:3000`, health `/`) |
| ALB | `workzenhr-alb`; `:443` default → web TG, prio 5 `/api/*` → core-java TG, prio 10 `/socket.io/*` → notify TG, prio 16 `api.workzenhr.in` → core-java TG |
| ACM | new wildcard cert `workzenhr.in + *.workzenhr.in` (`6c69a5d9-e7f7-4a92-bff4-e28f7994aafd`), attached to the listener |
| Database | Neon project `workzenhr-singapore` (Singapore), database `workzenhr_java`; Flyway V1..V43 applied at boot (the old app's DSN points at the same project) |
| Secrets | new `workzenhr/{java-db-url, java-db-username, java-db-password, java-redis-url, custom-fields-encryption-key}`; old secrets untouched |
| Redis | reused ElastiCache via `java-redis-url` (same auth, logical DB `/1`) |
| Documents | S3 `workzenhr-storage-040356032709` via the new `S3DocumentStorageService` |
| DNS | apex + `*.workzenhr.in` → ALB (proxied), SSL mode Full (strict) |

## Verification evidence

- Backend suite: 2452 tests, 0 failures, BUILD SUCCESS (59 skipped, including the opt-in
  DB-backed RLS/integration suites, which need a disposable database).
- Flyway proof + boot: `Successfully applied 43 migrations`, `Started WorkzenhrApplication`.
- Platform login through the ALB: `POST /api/v1/auth/platform-login` → 200, `SUPER_ADMIN`, `mustChangePassword: true`.
- Post-switch probes: `https://workzenhr.in/` 200, `https://platform.workzenhr.in/` 200,
  `https://acme.workzenhr.in/` 200, `https://api.workzenhr.in/api/v1/public/plans` 200,
  `https://workzenhr.in/api/v1/public/plans` 200.
- End-to-end smoke after the final deploy: self-serve signup 200 → tenant-host login 200 →
  document upload 201 → object present in S3 under the tenant prefix → download 302
  (presigned) → S3 fetch 200 with identical bytes. Platform login re-verified 200.

## Notes / changes made along the way

- `V2__tenant_rls.sql`: role-attribute hardening wrapped in an exception-guarded DO block
  (Neon does not permit a non-superuser to set `SUPERUSER`/`BYPASSRLS`; platform RLS uses
  `app.scope`). Existing dev databases that applied the old V2 need `flyway repair`.
- `RlsTransactionConfiguration`: removed `@ConditionalOnBean` (user configurations parse
  before auto-configurations, so the condition never saw the auto-configured
  `EntityManagerFactory`/`DataSource` and the RLS binding was silently never installed).
- Platform scope no longer does `SET ROLE workzenhr_platform` (it has no `BYPASSRLS` on
  Neon and is RLS-bound on tenant tables); it runs as the connection role and sets
  `app.scope = 'platform'`. Verified by platform login + smoke flows.
- Old wildcard Worker route `*.workzenhr.in/*` (`workzen-proxy`) deleted: it rewrote all
  wildcard traffic to the old Pages app. The new stack resolves tenants from the Host
  header itself. The script itself still exists and can be deleted later.
- `S3DocumentStorageService` now refuses to start with a blank bucket, and an unknown
  `STORAGE_DRIVER` value fails fast.
- New AWS SDK v2 `s3` dependency + `S3DocumentStorageService`/`S3DocumentStorageConfig`.
- `workzenhr/ecs-execution` inline policy extended with the five new secret ARNs.
- Frontend Dockerfile bakes `NEXT_PUBLIC_BASE_DOMAIN`.

## Rollback (keep for 3–7 days)

1. Cloudflare: apex + wildcard CNAME back to `workzen-web.pages.dev`; SSL mode back to Flexible.
2. ALB: default action back to `workzenhr-core-tg`; delete rules 5/16 if needed.
3. `workzenhr-core-java` and `workzenhr-web` services can be scaled to 0.
4. Old stack is intact: `workzenhr-core` (rev 48), `workzenhr-notify` (0), `workzenhr-worker` (0),
   old Neon DB, old secrets, Pages project.

## Follow-ups

- Rotate the temporary platform admin password (first login forces it).
- RLS role split (migrator vs runtime) and least-privilege DB user.
- S3 driver hardening (SSE-KMS?, presign tests), document-driver integration test.
- GitHub org repo sync + CI for the new stack (old workflows still auto-deploy on main push).
- Terraform (`workzenhr/infra`) does not yet manage the new services/TG/rules/cert: adopt them.
- Delete old stack (Pages, old DB/secrets, old ECS services/TGs) after the stable window.
