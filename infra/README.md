# Infrastructure

Two ways to run WorkZenHR: Docker Compose for a self-hosted single host,
Terraform for AWS. Both run the same image, which starts two processes from one
build - the Next.js server and the BullMQ worker.

| Path | Contains |
|---|---|
| `docker/` | Production Dockerfile (3 stages), 6-service Compose stack, Caddy vhosts, Postgres init script, `.env.example` |
| `terraform/` | AWS: VPC, ALB, ECS Fargate (web + worker containers), ElastiCache Redis, S3, CloudWatch, autoscaling |
| `scripts/verify.sh` | The full gate: prisma generate, typecheck, lint, tests, mobile typecheck, optional `--build` |

## The two-process model

The image is built once and run twice:

| Process | Command | Does |
|---|---|---|
| `web` | `node server.js` (standalone) | HTTP. Enqueues payroll runs above `PAYROLL_ASYNC_MIN_EMPLOYEES` |
| `worker` | `node /app/worker.mjs` (task `command`, which the image entrypoint `exec`s) | Drains the payroll queue and the orphan sweep against the same database |

Payroll below the threshold is computed inside the request, so preflight failures
stay ordinary 4xx responses. If the worker is missing, the app detects no consumer
(`hasPayrollConsumer`) and computes in-request instead of leaving a run stuck at
`QUEUED`.

## Resource and log limits

Every long-running Compose service carries a `deploy.resources.limits` cap and a shared
json-file log policy (10 MB x 3; the one-shot `migrate` service is exempt). Without the caps one runaway image build or
payroll job starves Postgres, and without rotation `/var/lib/docker` grows until
the host is unusable. `postgres` also runs with `max_connections=200`: the two
Prisma pools already account for 80 connections, which is close enough to the
stock 100 that a psql session could take the last one.

`worker` gets `stop_grace_period: 60s` so a payroll run in flight can finish on
redeploy; the same reasoning puts `stopTimeout = 60` on the ECS container.

## Measured (local, Docker Desktop, no database)

| Metric | Value | Note |
|---|---|---|
| Runtime image | ~300 MB of layers (117 MB of it the standalone server); ~100 MB packed, which is what ECR stores and ECS pulls | 445 MB as `docker images` reported it before the prune; the same figure now reads 399 MB |
| Cold start to first HTTP response | 1.3 s | `node server.js` from the standalone output |
| Idle RSS, `web` container | 77 MB | against a 2 GB cap - the cap is headroom, not a plan |
| No-change rebuild | 4 s | BuildKit cache mounts; a source edit re-runs only `next build` |

Three things dominate the image and there is little left to shave: the Alpine
Node base (155 MB), the standalone server (117 MB, of which `@prisma` plus
`.prisma` is 48 MB of generated client and native query engine), and sharp's
libvips (18 MB, required by `next/image`). `@prisma/client/runtime` used to ship
five base64 WASM engines (one per database vendor, `.js` and `.mjs` each) that a
Node runtime never loads; they are deleted in the builder stage, so the layer
that lands in the image is already small. A delete in the runner saves nothing -
it only adds a whiteout over data that is still there.

## Cost levers, in order of effect

| Lever | Effect | What it costs to flip |
|---|---|---|
| `app_count` (4) and autoscale `min_capacity` (2) | Fargate is billed per task-second; this is the only line item that moves the bill by 2x | Capacity headroom. Autoscaling already covers spikes above the floor |
| ARM64 / Graviton tasks | ~20% lower Fargate vCPU and GB rate for the same work | `platforms: linux/arm64` in the build workflow and `cpu_architecture = "ARM64"` on the task definition; Prisma, sharp and Next all publish arm64 builds |
| ElastiCache node size | One `cache.t4g.micro` is the smallest bill in the stack | Nothing to save; do not shrink |
| ECR lifecycle policy | Image storage plus pull latency on every task start | A repository resource; today `workzen-web` is created outside this module |
| Log retention | 30-day retention is set; non-production could drop to 7 | One variable change |

Right-sizing the task itself is not on the list on purpose: 1 vCPU is the
smallest Fargate size that allows 2 GB, and the measured idle footprint is 77 MB,
so the only real memory win is moving to 0.5 vCPU with 1 GB - at the risk of
stalling image optimization and payroll imports under CPU contention.

## Database roles

RLS needs two connections, and both Compose and Terraform refuse to conflate them:

| Variable | Role | Used for |
|---|---|---|
| `DATABASE_URL` | non-owner, no `BYPASSRLS` | All tenant-scoped queries. RLS actually applies |
| `PLATFORM_DATABASE_URL` | owner or `BYPASSRLS` | Auth, sessions, platform console, cross-tenant sweeps - reads that happen before a tenant context exists |

Pointing both at one role either makes RLS decorative or breaks tenant login. Compose
creates the runtime role with `docker/init/10-rls-app-role.sh` on first boot; on
Terraform the two values come from two separate Secrets Manager entries and a
`check` block fails the plan if they are the same secret. See
[../doc/POSTGRES_RLS.md](../doc/POSTGRES_RLS.md).

## The domain variable

One variable decides every host: `NEXT_PUBLIC_APP_ROOT_DOMAIN`.

| Value | Apex | Tenant | Platform |
|---|---|---|---|
| `localhost:3000` | `localhost:3000` | `{slug}.localhost:3000` | `admin.localhost:3000` |
| `workzenhr.in` | `workzenhr.in`, `www.workzenhr.in` | `{slug}.workzenhr.in` | `admin.workzenhr.in` |

Parsing lives in `apps/web/src/lib/host.ts`. `NEXT_PUBLIC_*` values are baked into
the client bundle at build time, so changing them requires a rebuild, not just a
restart - Compose passes them as build args for that reason.

## Environment variables that matter

| Variable | Purpose |
|---|---|
| `SESSION_SECRET` | Signs session material. Required in every environment |
| `REDIS_URL` | Rate limiting, queues, caching. Required in production |
| `S3_BUCKET_NAME` (+ `S3_REGION`, optional `S3_ENDPOINT`, `S3_ACCESS_KEY_ID`/`S3_SECRET_ACCESS_KEY`) | Document and payslip storage. `ALLOW_LOCAL_DOCUMENT_STORAGE=true` is the dev-only fallback |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Billing. `RAZORPAY_MOCK=true` in dev only |
| `OTP_SES_FROM`, `OTP_AWS_SES_REGION`, `OTP_AWS_PHONE_REGION`, `OTP_PHONE_NUMBER_TO_POOL`; or `SMTP_*` | OTP delivery. `OTP_DEMO_MODE=true` in dev only |
| `TRUSTED_PROXY_HOPS` | How many proxies to trust when reading the client IP. Without it, rate limits key on the proxy and every user shares a bucket |
| `AUTH_COOKIE_SECURE` | `false` only for plain-HTTP local deployments |
| `COOKIE_DOMAIN` | `.workzenhr.in` in production so the session crosses subdomains |

Production boot is validated: a missing value throws, and `RAZORPAY_MOCK=true`,
`OTP_DEMO_MODE=true` or `ALLOW_VIRTUAL_HOST_HEADER=true` abort the process
(`apps/web/src/instrumentation.ts`).

## Quickstart

Docker Compose:

```bash
cd infra/docker
cp .env.example .env        # fill in POSTGRES_PASSWORD, APP_DB_PASSWORD, SESSION_SECRET
docker compose up -d --build
docker compose ps           # migrate should have exited 0
```

Terraform:

```bash
cd infra/terraform
cp terraform.tfvars.example terraform.tfvars   # real ACM + Secrets Manager ARNs
terraform init && terraform plan && terraform apply
```

Then `infra/scripts/verify.sh` for the full gate. Details in
[docker/README.md](docker/README.md) and [terraform/README.md](terraform/README.md).

## Not optimised yet

These are deliberate gaps, not oversights - each one costs money, requires a
replacement, or needs decisions this repo does not own:

| Gap | Consequence | Cheap fix |
|---|---|---|
| No remote Terraform state | No locking, no history; two operators can clobber each other | Uncomment the `backend "s3"` block in `terraform/providers.tf` and bootstrap the bucket + lock table |
| Redis has no auth, TLS or encryption at rest | A network neighbour inside the VPC can read the queue and sessions cache | `transit_encryption_enabled`, `at_rest_encryption_enabled`, `auth_token` - replaces the cluster |
| ECS tasks run in public subnets with public IPs | No NAT, so egress works, but the task ENI is internet-reachable (security groups are the only control) | Move to private subnets + NAT gateway, or VPC endpoints (S3, ECR, logs) |
| ECR repository is not managed here | Deploy pushes to `workzen-web`; no lifecycle policy, so every image is kept forever | Add `aws_ecr_repository` + `aws_ecr_lifecycle_policy` (keep last 20) |
| No ALB access logs or WAF | Post-incident triage has no request history; nothing filters malicious traffic | Access-log bucket + `aws_wafv2_web_acl` |
| No ECS Exec | Debugging means redeploying with a shell | `enable_execute_command = true` plus the SSM policy |

Alarms are no longer in this table: setting `alarm_email` creates an SNS topic and
three alarms (edge 5xx, app 5xx, tasks failing health checks).
