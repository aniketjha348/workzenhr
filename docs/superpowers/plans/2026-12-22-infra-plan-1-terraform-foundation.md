# Infra Plan 1: Terraform Foundation + First Import Slice + CI Gate

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A real Terraform root for production under `infra/terraform/`, with ECR, CloudWatch log groups and the cost budget imported into a NEW state key (zero-diff plan), plus the mail-failure alarm and a CI Terraform gate.

**Architecture:** `infra/terraform/live/prod` is a single root module using the existing S3 state bucket `workzenhr-tfstate-040356032709` under a new key `workzenhr/prod-v2.tfstate` and the existing lock table `workzenhr-tf-lock`. Existing live resources are adopted with committed `import` blocks and `terraform plan -generate-config-out`, so nothing is recreated. The old `workzenhr/prod.tfstate` is never read or written by this code.

**Tech Stack:** Terraform 1.17.2, AWS provider ~> 6.0, AWS CLI, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-22-infra-terraform-cicd-design.md`

## Global Constraints

- Terraform commands run with real AWS credentials; NEVER run `terraform apply` or `destroy` in this plan without the owner's explicit approval. `import` writes state only (allowed); `plan` is read-only.
- Zero-diff gate: `terraform plan -detailed-exitcode` must exit 0 for imported resources before any deliberate change is layered on.
- Never commit `*.tfstate*`, `.terraform/`, plan files or generated config. `.gitignore` is updated first.
- No `default_tags` in this plan: imported resources do not carry those tags and would produce perpetual diffs. Tags are added per resource deliberately later.
- Secrets are never read into config: `aws_secretsmanager_secret` containers only (Plan 3), and never `secret_string`.
- `terraform fmt -check` and `terraform validate` must pass before every commit.
- Backend suite: `cd backend && .\mvnw.cmd -B -ntp test`; frontend gate unchanged.

## Review Focus

- Importing an ECR repository or log group must never plan a replacement (check `# forces replacement` in the plan).
- The new state key must not collide with `workzenhr/prod.tfstate`; a `terraform state list` in the new root shows only what this plan imported.
- `use_lockfile`/DynamoDB locking must be active so two plans cannot corrupt state.
- The mail alarm must fire on the real log pattern `Mail send failed` in `/ecs/workzenhr-core`.
- Budget import must match the live budget exactly (amount, unit, time unit, notifications), or the plan will keep showing updates.

---

### Task 1: Terraform root skeleton and state backend

**Files:**
- Modify: `.gitignore`
- Create: `infra/terraform/live/prod/backend.tf`
- Create: `infra/terraform/live/prod/providers.tf`
- Create: `infra/terraform/live/prod/main.tf`
- Create: `infra/terraform/live/prod/outputs.tf`
- Create: `infra/terraform/live/prod/terraform.tfvars`
- Modify: `infra/terraform/README.md`

**Interfaces:**
- Produces: the root module every later task adds to; state key `workzenhr/prod-v2.tfstate`; AWS provider pinned by `.terraform.lock.hcl`.

- [ ] **Step 1: Ignore Terraform scratch**

Append to `.gitignore`:

```
# Terraform
.terraform/
*.tfstate
*.tfstate.*
*.tfplan
crash.log
generated.tf
```

- [ ] **Step 2: Write the backend and providers**

`backend.tf`:

```hcl
terraform {
  # New key: the legacy workzenhr/prod.tfstate is reference-only and must
  # never be written by this root.
  backend "s3" {
    bucket         = "workzenhr-tfstate-040356032709"
    key            = "workzenhr/prod-v2.tfstate"
    region         = "ap-south-1"
    dynamodb_table = "workzenhr-tf-lock"
    encrypt        = true
  }
}
```

`providers.tf`:

```hcl
terraform {
  required_version = ">= 1.10"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
  }
}

provider "aws" {
  region = var.aws_region
}
```

- [ ] **Step 3: Variables and empty root**

`main.tf` starts with the variables (no default_tags by design):

```hcl
variable "aws_region" {
  type    = string
  default = "ap-south-1"
}

variable "account_id" {
  type = string
}
```

`terraform.tfvars`: `account_id = "040356032709"` (no secrets).

`outputs.tf` may stay empty except a `state_key` output for documentation:

```hcl
output "state_key" {
  value = "workzenhr/prod-v2.tfstate"
}
```

- [ ] **Step 4: Init and verify the backend**

Run: `cd infra/terraform/live/prod; terraform init`
Expected: "Successfully configured the backend \"s3\"!" and a provider version resolved (6.x).
Run: `terraform state list`
Expected: empty output (new key, nothing imported yet).

- [ ] **Step 5: Format, validate, commit**

Run: `terraform fmt -check; terraform validate`
Expected: no output from fmt, "Success! The configuration is valid."

```bash
git add .gitignore infra/terraform/live/prod infra/terraform/README.md
git commit -m "chore(infra): add terraform root and remote state backend"
```

---

### Task 2: Import ECR repositories

**Files:**
- Create: `infra/terraform/live/prod/ecr.tf` (import blocks + repositories + lifecycle)
- Modify: `infra/terraform/live/prod/main.tf` (only if a data source is needed)

**Interfaces:**
- Consumes: Task 1 root and state.
- Produces: `aws_ecr_repository.core` (name `workzenhr/core`), `aws_ecr_repository.web` (name `workzenhr/web`), with `image_tag_mutability = "IMMUTABLE"` if that is the live setting.

- [ ] **Step 1: Read the live repositories (read-only)**

Run: `aws ecr describe-repositories --region ap-south-1 --query "repositories[?starts_with(repositoryName, 'workzenhr/')].{name:repositoryName,immutable:imageTagMutability,scan:imageScanningConfiguration.scanOnPush}"`

- [ ] **Step 2: Write import blocks and generate config**

`ecr.tf` with one block per live repo:

```hcl
import {
  to = aws_ecr_repository.core
  id = "workzenhr/core"
}

import {
  to = aws_ecr_repository.web
  id = "workzenhr/web"
}
```

Then: `terraform plan -generate-config-out=generated-ecr.tf`
Move the generated `resource` blocks into `ecr.tf` (delete `generated-ecr.tf`) and adjust:
- `image_tag_mutability` and `image_scanning_configuration` must match Step 1.
- Remove generated tags/attributes that the live resource does not have.
- `lifecycle { prevent_destroy = true }` on each repository.

Also import the existing lifecycle policies (`aws_ecr_lifecycle_policy` for each repo that has one) with `id = "<repo-name>"` and `lifecycle_policy` read from `aws ecr get-lifecycle-policy`.

- [ ] **Step 3: Prove zero diff**

Run: `terraform plan -detailed-exitcode`
Expected: exit code 0, "No changes." (exit 2 means a diff remains; fix config until 0; any `forces replacement` line is a hard stop.)

- [ ] **Step 4: Deliberate lifecycle optimization (separate commit)**

Update each lifecycle policy to keep 10 tagged images (was 30) and expire untagged after 3 days (was 7). Policies less than 100 KB only (ECR rule). This plan will show an in-place update, not zero-diff; capture it:

```
aws_ecr_lifecycle_policy has changed
```

Apply is NOT part of this plan; report the pending update.

- [ ] **Step 5: Commit**

```bash
git add infra/terraform/live/prod/ecr.tf
git commit -m "feat(infra): import ECR repositories into terraform"
```

---

### Task 3: Import CloudWatch log groups and create the mail-failure alarm

**Files:**
- Create: `infra/terraform/live/prod/observability.tf`

**Interfaces:**
- Consumes: Task 1 root.
- Produces: `aws_cloudwatch_log_group.core`, `.web`, `.container_insights`; `aws_cloudwatch_log_metric_filter.mail_send_failed`; `aws_cloudwatch_metric_alarm.mail_send_failed`; SNS topic imported as `aws_sns_topic.alerts` (`workzenhr-alerts`).

- [ ] **Step 1: List live log groups and retention (read-only)**

Run: `aws logs describe-log-groups --region ap-south-1 --query "logGroups[?contains(logGroupName, 'workzenhr')].{name:logGroupName,retention:retentionInDays}"`

- [ ] **Step 2: Import the log groups**

`import` blocks for each live group, `aws_cloudwatch_log_group` resources with `name` and `retention_in_days` exactly as live, plus `prevent_destroy = true`. Generate config with `-generate-config-out` as in Task 2, then `terraform plan -detailed-exitcode` → 0.

- [ ] **Step 3: Import the SNS alerts topic**

`aws_sns_topic.alerts` with `id = "workzenhr-alerts"` (import). Do not manage its subscriptions yet.

- [ ] **Step 4: Create the mail-failure alarm**

```hcl
resource "aws_cloudwatch_log_metric_filter" "mail_send_failed" {
  name           = "workzenhr-mail-send-failed"
  log_group_name = aws_cloudwatch_log_group.core.name
  pattern        = "\"Mail send failed\""
  metric_transformation {
    name      = "MailSendFailed"
    namespace = "WorkZenHR/Mail"
    value     = "1"
  }
}

resource "aws_cloudwatch_metric_alarm" "mail_send_failed" {
  alarm_name          = "workzenhr-mail-send-failed"
  namespace           = "WorkZenHR/Mail"
  metric_name         = "MailSendFailed"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alerts.arn]
}
```

- [ ] **Step 5: Plan, format, commit**

`terraform plan` should show exactly 2 resources to add (plus 0 changes on imports).
Run the frontend/backend gates only if code changed (not here), then:

```bash
git add infra/terraform/live/prod/observability.tf
git commit -m "feat(infra): import log groups and add mail failure alarm"
```

---

### Task 4: Import the AWS budget

**Files:**
- Create: `infra/terraform/live/prod/budgets.tf`

**Interfaces:**
- Consumes: `aws_sns_topic.alerts` (Task 3).
- Produces: `aws_budgets_budget.monthly` imported from the live "My Monthly Cost Budget".

- [ ] **Step 1: Read the live budget (read-only)**

Run: `aws budgets describe-budgets --account-id 040356032709 --query "Budgets[].{name:BudgetName,limit:BudgetLimit,type:BudgetType,timeUnit:TimeUnit,costTypes:CostTypes}"` and `aws budgets describe-notifications-for-budget --account-id 040356032709 --budget-name "My Monthly Cost Budget"`.

- [ ] **Step 2: Import with exact values**

`import { to = aws_budgets_budget.monthly; id = "040356032709:My Monthly Cost Budget" }`, config mirroring Step 1 exactly (amount, unit, time unit, cost filters). `lifecycle { prevent_destroy = true }`.

- [ ] **Step 3: Zero diff**

`terraform plan -detailed-exitcode` → 0.

- [ ] **Step 4: Commit**

```bash
git add infra/terraform/live/prod/budgets.tf
git commit -m "feat(infra): import monthly cost budget"
```

---

### Task 5: CI Terraform gate and deploy safety

**Files:**
- Modify: `.github/workflows/ci.yml`
- Modify: `.github/workflows/deploy.yml`

**Interfaces:**
- Consumes: `infra/terraform/**` from Tasks 1-4.
- Produces: an `infra` scope in the `changes` job and an `infra` job (`terraform fmt -check`, `terraform validate`, actionlint, shellcheck); production deploy no longer cancels an in-flight rollout.

- [ ] **Step 1: Extend the changes job**

Add an `infra` output matching `infra/**`, `.github/workflows/ci.yml`, `deploy/**`.

- [ ] **Step 2: Add the infra job**

```yaml
  infra:
    name: Infra (terraform + actions)
    needs: changes
    if: needs.changes.outputs.infra == 'true'
    runs-on: ubuntu-latest
    timeout-minutes: 10
    steps:
      - uses: actions/checkout@<pinned-sha> # keep the repo's pin style
        with: { persist-credentials: false }
      - uses: hashicorp/setup-terraform@<pinned-sha>
        with: { terraform_version: "1.17.2", terraform_wrapper: false }
      - name: Terraform fmt
        run: terraform fmt -check -recursive infra/terraform
      - name: Terraform init + validate
        working-directory: infra/terraform/live/prod
        run: terraform init -backend=false && terraform validate
      - name: actionlint
        run: docker run --rm -v "$PWD:/repo" -w /repo rhysd/actionlint:1.7.7
      - name: shellcheck
        run: shellcheck deploy/deploy-ecs.sh infra/iam/*.sh
```

`terraform init -backend=false` keeps CI credential-free (no plan yet; plan-with-OIDC comes after the IAM slice).

- [ ] **Step 3: Deploy concurrency**

In `deploy.yml` change `cancel-in-progress: true` to `false` for the production concurrency group so an in-flight ECS rollout is never aborted.

- [ ] **Step 4: Verify**

Run locally: `terraform fmt -check -recursive infra/terraform`.
Push the branch and confirm the `Infra` job runs and passes (frontend/backend jobs unaffected).

- [ ] **Step 5: Commit**

```bash
git add .github/workflows/ci.yml .github/workflows/deploy.yml
git commit -m "ci(infra): gate terraform and deploy safety"
```

---

## Execution notes

- Later plans: IAM import + OIDC-only deploy, ALB/ACM, Secrets/S3, Redis, ECS, SES.
- Applies of the ECR lifecycle change and any live resource change wait for the owner's approval of a reviewed plan.
- The old state remains untouched under `workzenhr/prod.tfstate` as reference.
