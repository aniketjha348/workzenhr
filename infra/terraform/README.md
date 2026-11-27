# Terraform deployment (AWS)

Provisions the AWS side of a production deployment: VPC, ALB with wildcard
host routing, ECS Fargate service, ElastiCache Redis, an S3 bucket for documents,
CloudWatch logs, optional alarms and CPU-based autoscaling.

**There is no database here.** PostgreSQL is Supabase; this module consumes two
Secrets Manager ARNs instead of creating an RDS instance. An earlier revision did
create RDS - if you remember that, the variable names below are what replaced it.

## What gets created

| Area | Resources |
|---|---|
| Network | VPC `10.0.0.0/16`, internet gateway, two public subnets, two private subnets, two database subnets, route tables |
| Load balancing | ALB (`drop_invalid_header_fields`), target group (health check on `/api/v1/platform/health`, expects exactly 200, 30s deregistration), HTTP listener, HTTPS listener when `certificate_arn` is set, wildcard host rule for `domain_name` and `*.domain_name` |
| Compute | ECS cluster (Container Insights on), task definition with **two containers**, service `desired_count = app_count`, circuit-breaker deployment with rollback, 60 s health-check grace |
| Cache | ElastiCache Redis 7.1 (`cache.t4g.micro`, single node) in the database subnets, reachable only from the ECS security group |
| Storage | S3 bucket, versioning, SSE (AES256), full public-access block, a bucket policy that denies plain HTTP, and a lifecycle that aborts abandoned multipart uploads (7 days) and expires noncurrent versions (90 days); access granted by an IAM policy on the ECS task role |
| Observability | CloudWatch log group, `awslogs` driver, 30-day retention |
| Alerting (opt-in) | With `alarm_email` set: SNS topic, email subscription, and three alarms - ALB 5xx, target 5xx, and tasks failing health checks |
| Scaling | Application Auto Scaling target 2-8 tasks, target-tracking on CPU |

## The two containers

Both run the same image:

| Container | Essential | Command | Purpose |
|---|---|---|---|
| `web` | yes | image entrypoint (`server.js`) | HTTP |
| `worker` | no | `node /app/worker.mjs` | Drains the payroll queue. `stopTimeout = 60` so a run in flight can commit before ECS escalates to SIGKILL |

The worker is deliberately non-essential: if it dies the task keeps serving, and the
app detects the missing consumer (`hasPayrollConsumer`) and computes payroll inside
the request instead of leaving runs at `QUEUED`.

## Database roles, enforced at plan time

`database_url_secret_arn` must hold the non-owner role (RLS applies) and
`platform_database_url_secret_arn` the owner/`BYPASSRLS` role (auth and platform
reads). A `check` block fails the plan if the two ARNs are identical, and the task
definition has preconditions that refuse a production apply with an empty
`certificate_arn` or missing secret ARNs.

## Required variables

| Variable | Notes |
|---|---|
| `certificate_arn` | ACM certificate covering the apex and `*.domain`. Required in production |
| `database_url_secret_arn`, `platform_database_url_secret_arn` | Two different secrets |
| `session_secret_secret_arn` | `SESSION_SECRET` |
| `razorpay_key_id_secret_arn`, `razorpay_key_secret_secret_arn`, `razorpay_webhook_secret_secret_arn` | Billing |
| `aws_region` | Default `ap-south-1` |
| `domain_name` | Default `workzenhr.in`; becomes `NEXT_PUBLIC_APP_ROOT_DOMAIN`, `APP_DOMAIN`, `COOKIE_DOMAIN=.{domain}` |
| `app_image` | ECR image URI. The image must already exist |
| `app_count`, `fargate_cpu`, `fargate_memory` | Defaults 4 / 1024 / 2048 |
| `otp_ses_from`, `otp_phone_number_to_pool` | OTP sender identity and optional SMS pool |

Copy `terraform.tfvars.example` and fill it in. Never commit `terraform.tfvars`
(both it and `*.tfstate` are gitignored).

The task definition also pins `TRUSTED_PROXY_HOPS = "1"`: the ALB is the only hop,
and without it every rate limit and every audit row keys on the ALB's own address.

## Validate before applying

`terraform validate` is provider-aware, so it needs `init` first. It catches errors
that `fmt` and reading the file do not: an earlier revision shipped
`deregistration_delay { timeout_seconds = 30 }`, which is not a block in the AWS
provider, and the module could not plan at all.

```bash
terraform init -backend=false
terraform fmt -check -diff
terraform validate
```

## Apply

```bash
cd infra/terraform
cp terraform.tfvars.example terraform.tfvars   # real ARNs
terraform init
terraform plan
terraform apply
```

Then point DNS at the ALB: an alias record for the apex and a wildcard record for
`*.domain` (both use the `alb_dns_name` / `alb_zone_id` outputs). TLS terminates on
the ALB with `ELBSecurityPolicy-TLS13-1-2-2021-06`.

## Known gaps

These are real and worth knowing before you rely on the module:

- **Tasks run in the public subnets with public IPs**
  (`network_configuration` uses `aws_subnet.public`, `assign_public_ip = true`).
  There is no NAT gateway, so this is what makes outbound access work, but it
  contradicts the intent recorded in `variables.tf`, where the private subnets are
  described as "where ECS tasks run". The private and database subnet groups are
  created and only the latter is used (by ElastiCache).
- **No RDS, no backups in this stack.** Database backups are Supabase's
  responsibility; set a retention policy there.
- **Single-node Redis** with `num_cache_nodes = 1` and no automatic failover. Queue
  durability depends on it, so a HA ElastiCache replication group is the next step
  for anything beyond a first production cut.
- **No WAF, no CloudFront.** The ALB is internet-facing and the app's own header
  policy does the work.
- **No ALB access logs.** Alarms exist once `alarm_email` is set, but there is still
  no request-level history for triage: an alarm says "5xx spiked", not which path.
- **No ECR repository and no image lifecycle.** The deploy workflow pushes to
  `workzen-web`; nothing here creates it, and every image is kept forever.
- **No remote state.** The `backend "s3"` block in `providers.tf` is commented out,
  so state is local and nothing prevents two concurrent applies.
- **`.terraform.lock.hcl` is gitignored** (root `.gitignore`), so each machine can
  resolve a different patch version inside the `~> 5.30` constraint. Commit it once
  the module is under review.
- **Redis has no auth, TLS or at-rest encryption.** `transit_encryption_enabled`,
  `at_rest_encryption_enabled` and `auth_token` would need the app to build a
  `rediss://` URL and pass the token, so enabling them is a change on both sides.
- **No ECS Exec.** `enable_execute_command` is off, so debugging means a redeploy.
