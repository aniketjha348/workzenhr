# Infrastructure, CI/CD and Terraform Completion — Design

Date: 2026-12-22
Status: Draft for approval
Owner: Aniket (product) · implemented by agent teams

## Intent and why

WorkZen HR runs in production on AWS ECS (account 040356032709,
ap-south-1) but almost none of that infrastructure is reproducible: ECS,
ALB, ACM, ECR, S3, ElastiCache, Secrets Manager, CloudWatch and IAM were
created by hand. The repo's `infra/terraform/` is a README placeholder.
A lost or recreated account cannot be rebuilt, drift is invisible, and
there is no disaster-recovery path.

At the same time the account carries real security gaps (no CloudTrail,
no GuardDuty, an SSH security group open to the world, no IAM password
policy, Redis without at-rest encryption) and several cost/CICD
inefficiencies. The owner wants enterprise-grade CI/CD, organized infra,
Terraform, cost optimization and security.

## What we found (evidence base)

- **Repo:** CI (`ci.yml`) is solid (frontend/backend/e2e/backend-integration
  + gate), deploy (`deploy.yml`) uses OIDC with a static-key fallback,
  security scans exist (`security.yml`) but don't gate deploys. No IaC in
  the repo. `deploy/deploy-ecs.sh` is brittle and re-registers the live
  task definition on every deploy.
- **Existing Terraform state:** S3 `workzenhr-tfstate-040356032709`,
  key `workzenhr/prod.tfstate` (258 KB, 2026-12-07), lock table
  `workzenhr-tf-lock`. The state manages ALB/listeners/target groups, ACM,
  ECS cluster/services (core, notify, worker), ECR repos,
  ElastiCache, IAM roles (including `github_deploy`, `github_terraform`,
  `github_terraform_plan`), log groups and alarms. **Its Terraform code is
  not on this machine** (searched D:, the user directories and WSL home);
  the state is stale relative to the running services (notify/worker no
  longer run, task definitions advanced to :131/:87).
- **Live account:** ~$85-90/month estimated (Budget shows $62.57 spent by
  day 22). Top drivers: ECS Fargate ~$31, ALB ~$25, WAF ~$15, ElastiCache
  ~$10, Secrets Manager ~$3, ECR ~$2. 272 ECS task revisions and 18.9 GB
  of ECR images have accumulated.
- **Security:** root MFA on, S3 public access blocked, ALB logs/WAF/
  deletion protection on, budget set. Missing: CloudTrail, GuardDuty, IAM
  password policy, EBS default encryption; SSH open to 0.0.0.0/0 on an
  unused SG; Redis at-rest encryption off and single-AZ; two long-lived
  IAM user keys; all secrets without rotation.

## Goals

1. Every production AWS resource that matters is codified in Terraform,
   with imports that never recreate stateful resources.
2. CI/CD is enterprise-grade: OIDC only, immutable image promotion,
   gated security scans, deploy safety (circuit breaker, no cancel of
   in-flight deploys), and linted infra code.
3. `infra/` is organized as a real IaC layout instead of snapshots.
4. Security P1s are closed; costs are trimmed where safe.

## Non-goals

- Migrating DNS/CDN off Cloudflare, or the database off Neon.
- Multi-region / full disaster-recovery drills.
- Re-architecting ECS (e.g. moving to EKS).
- Managing application secrets' *values* in Terraform.

## Anti-goals

- Any plan containing `destroy` of a stateful resource.
- Recreating the ALB, ECS services, Redis, ECR repos or S3 buckets.
- Storing secrets in code or committing state (`*.tfstate` must stay out
  of git; `.gitignore` entries included).
- Applying AWS changes without an approved plan.

## Constraints

- The stack is live: plan-only until a zero-diff plan is reviewed; applies
  only after explicit owner approval.
- Terraform 1.17.2 is installed (Windows). State backend is the existing
  S3 bucket; use a **new state key** and leave the old state untouched.
- Deploy remains owned by `deploy/deploy-ecs.sh` until Terraform-owned task
  definitions are proven.
- Repo gate before push: frontend `tsc`/`eslint`/`bun test` and backend
  `mvnw test`.
- No secrets committed; no attribution trailers.

## Approaches considered

### A. Terraform strategy

1. **Reconstruct the config from the old state.** Single source, but the
   unknown code and stale state make every plan dangerous, and resources
   created since Dec 7 are missing.
2. **Fresh state key + import slices (chosen).** Write new config under
   `infra/terraform/`, import live resources into a NEW state key
   (`workzenhr/prod-v2.tfstate`), prove zero-diff per slice, and retire
   the old state only after a backup. The old state stays as reference.
3. **No Terraform.** Rejected: the owner explicitly asked for it.

### B. CI/CD depth

1. **Targeted fixes.** Cheap but leaves the static-key path and untested
   deploy tooling.
2. **Full hardening (chosen).** OIDC only, actionlint/shellcheck,
   build-once-promote-by-digest, scan the shipped arm64 image, deploy
   circuit breaker, no cancel-in-progress for production, terraform
   plan on PR.

### C. Security remediation timing

1. **Wait for Terraform.** All fixes codified, but gaps stay live for weeks.
2. **Fix live now, codify as we go (chosen).** CloudTrail, GuardDuty, IAM
   password policy, SG cleanup, EBS default encryption, Redis at-rest
   encryption are applied via CLI now and imported in the matching slice.

## Design

### 1. `infra/` layout

```
infra/
├─ README.md                    # inventory + how to run each piece
├─ ecs/                         # reference task-def snapshots (kept, documented)
├─ iam/                         # OIDC trust + deploy policy (kept; Terraform owns the role later)
├─ docker/                      # local/staging compose + Caddy (kept)
├─ github/                      # branch protection scripts (kept)
└─ terraform/
   ├─ bootstrap/                # verifies existing state bucket/lock table (import, not create)
   ├─ modules/{iam,ecr,logs,alb,ecs-cluster,ecs-service,storage,ses,budgets,alarms}/
   └─ live/prod/{backend.tf,providers.tf,main.tf,imports.tf,outputs.tf,prod.tfvars}
```

- Root `.gitignore` gains `*.tfstate*`, `.terraform/`, `crash.log`,
  `*.tfplan`, `generated.tf`.
- `infra/README.md` becomes the single inventory of every AWS resource,
  its Terraform module and its import status.

### 2. Terraform import slices (each ends with a zero-diff plan)

1. **S1 IAM + ECR + log groups + alarms/budgets.** Import OIDC provider,
   ECS roles, ECR repos (with lifecycle), log groups (retention),
   existing alarms; create the mail-failure alarm and budget.
2. **S2 Network/ALB/ACM.** Import VPC data, SGs, ALB, listeners/rules,
   target groups, ACM cert.
3. **S3 Secrets containers + S3 storage.** Secret containers with
   `ignore_changes = [secret_string]`; S3 bucket with versioning,
   SSE, public-access block, lifecycle for ALB logs.
4. **S4 ElastiCache.** Import replication group/subnet group/params; turn
   at-rest encryption on in a reviewed maintenance window.
5. **S5 ECS cluster + services + task-def shells.** Services keep
   `ignore_changes = [task_definition, desired_count]` while the deploy
   script rolls images; deployment circuit breaker enabled.
6. **S6 SES + leftovers.** Domain identity/DKIM already verified; SMTP
   user stays until replaced by a role.

Guardrails: `prevent_destroy` on S3, ECR, secrets, log groups, Redis, ALB,
ACM, IAM roles; `deletion_protection` on ALB; CI runs `terraform plan`
only and fails the job if the plan contains destroy of a protected
resource.

### 3. CI/CD hardening

- `ci.yml` gains an `infra` scope: `terraform fmt -check`,
  `terraform validate`, `terraform plan` (OIDC, read-only) on PRs touching
  `infra/**`; actionlint and shellcheck for workflows/scripts.
- `deploy.yml`: remove the static-key path; scope the OIDC trust to the
  `production` environment; `cancel-in-progress: false` for production;
  build once in CI, promote the exact digest; enable ECS deployment
  circuit breaker with rollback; validate caller identity in the script.
- `security.yml`: run on push to main too, scan the same arm64 image, and
  make Trivy/secrets findings a deploy gate for Criticals.
- Dockerfiles: pin base images by digest, drop `apk upgrade`, refresh bases
  on a schedule.

### 4. Security remediation (live now, codified in S1/S3/S4)

- Enable CloudTrail (multi-region trail into an existing/new S3 bucket)
  and GuardDuty.
- Set an IAM account password policy.
- Delete the unused `launch-wizard-1` SSH security group (no instances).
- Enable EBS default encryption.
- Redis at-rest encryption on; consider a second AZ only if cost allows.
- Retire the legacy `workzenhr-github-deploy` IAM user access key after
  OIDC-only deploys land; keep the SES SMTP key until replaced.

### 5. Scalability and cost optimization (must survive 100k users)

Principle: pay for a small, highly-available baseline; let load add capacity
automatically; optimize everything that is idle or wasted.

**What breaks today at 100k users (fix regardless of cost):**
- One Fargate task per service = one restart or AZ event is an outage.
  Minimum 2 tasks per service, spread across AZs.
- ElastiCache Redis is a single node in one AZ. Sessions, locks and rate
  limits die with it. Move to a multi-AZ replication group with automatic
  failover before real traffic.
- Neon Postgres connection limits: the pooled endpoint (PgBouncer) must be
  used, and the Java pool sized to the instance limit.
- The Java service has 0.5 vCPU/1 GB with CPU-based autoscaling from the old
  state; target-tracking policies (CPU 60%, ALB request count) with sane
  max caps are required.

**Scale design:**
- ALB + WAF scale horizontally by design; Cloudflare in front absorbs
  caching and edge rate limiting.
- ECS services: min 2, autoscaling target-tracking (CPU + requests per
  target), deployment circuit breaker with rollback.
- Backend stateless (sessions in Redis/DB), so horizontal only.
- Database: Neon autoscaling reads + read replicas if needed; pooling.
- Redis multi-AZ (2 nodes) for HA; scale node size when memory warrants.
- Load test before declaring readiness (k6 or Playwright-driven burst).

**Cost levers that do not trade away scale:**
- ECR lifecycle: keep 10 tagged (from 30), untagged 3 days.
- S3 lifecycles (ALB logs 90 days), log-group retention already set.
- Fargate Spot for non-critical workers/notify (not core/web).
- One-year no-upfront Compute Savings Plan once the baseline is stable
  (worth it at 100k-user scale, marginal at today's ~$85/mo).
- Right-size: web is already at the Fargate minimum; core stays 0.5-1 vCPU
  until load tests say otherwise.
- Budget alerts at 50/80/100% of a new scale-aware budget.

**Rough cost envelope:** today ~$85-90/mo; HA baseline (2 tasks each,
multi-AZ Redis) ~$150/mo; at 100k users with autoscaling maybe
$300-600/mo depending on real traffic. That is the price of not falling
over; Savings Plans and Spot trim 20-40% of the steady state.


## Decisions made here (my calls, correct me)

- Fresh Terraform state key; the old state is never modified, only kept
  as reference and backed up.
- Import-first, plan-only; no `apply` without a reviewed zero-diff plan.
- Security fixes go live now and are codified in the matching slice.
- Deploy script keeps ownership of task definitions until S5 proves the
  Terraform-owned ones.
- Savings Plans deferred until the HA baseline is stable; Spot for
  non-critical workers from day one.
- Scalability is a hard constraint: cost work must never reduce the
  ability to survive a 100k-user burst (HA baseline first, optimize idle
  waste second).

## Builder-check resolutions (my calls)

1. **Terraform identity:** all Terraform/CLI work runs as a dedicated
   `workzenhr-terraform-admin` IAM role assumed from the current root
   session (the role, not root, executes imports/plans). Root is used only
   to create that role once; retiring root API access is on the security
   worklist, not silently ignored.
2. **Redis at-rest encryption:** S4 imports Redis as-is (zero-diff). At-rest
   encryption cannot be enabled in place, so it is a separate, explicitly
   approved maintenance cutover (snapshot → new encrypted group → app
   config deploy), not part of the import slice. Redis holds ephemeral
   sessions, locks and rate-limit state, so the data risk of the cutover is
   low; the downtime risk is documented instead of hidden.
3. **Who runs what:** the implementing session may run imports and plans
   (state-only writes, no AWS mutation). Any `apply` requires the owner's
   explicit approval of a reviewed zero-diff plan.
4. **IAM source of truth:** `infra/iam/` scripts stay authoritative until S1
   imports the roles into Terraform. Deploy keeps the static-key fallback
   only until one OIDC-only deploy is verified (the current deploy still
   uses static keys per its run log); then the fallback and the legacy
   `workzenhr-github-deploy` key are removed.
5. **GitHub plan:** no plan upgrade is assumed. CI/CD uses workflow-level
   gates; branch protection and environment reviewers stay documented as
   optional once the plan allows (`infra/github/protect-main.sh`).

## What is left to the builder

Exact module variable shapes, import block addresses per slice, CI job
matrix details, the CloudTrail bucket decision, and the order of the
security CLI changes relative to the S1 import.
