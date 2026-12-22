# Terraform

Production infrastructure is managed from `live/prod/`, a single root module.

- `live/prod/` — root module for production. Remote state lives in S3
  (`workzenhr-tfstate-040356032709`) under the key `workzenhr/prod-v2.tfstate`,
  locked via the DynamoDB table `workzenhr-tf-lock`.
  The legacy `workzenhr/prod.tfstate` key is reference-only: this root must
  never read or write it.
- `modules/` — reusable pieces (service, ecr-repo, alb-listener-rule), added
  when a second root needs them.

Existing resources (ECS services, ALB, ECR, IAM, Secrets Manager) were
provisioned by hand/CLI and are documented by the snapshots in `../ecs/` and
`../iam/`. Adopt them with `import` blocks (or `terraform import`); never
recreate live resources from scratch.

## Working in the prod root

```bash
cd infra/terraform/live/prod
terraform init      # needs AWS credentials for the S3 backend
terraform plan
terraform fmt -check
terraform validate
```

Provider versions are pinned by the committed `.terraform.lock.hcl`; commit
lock-file changes deliberately. Never commit `*.tfstate*`, `.terraform/`,
plan files or generated config (`.gitignore` covers them).

The budget alert email is supplied at plan/apply time via
`TF_VAR_budget_alert_email` and must never be committed (the GitHub repository
is public).

## Pre-apply checklist

CI never runs `terraform apply` (the infra job is fmt/validate only). Before
any apply:

- Run the full plan with the real `TF_VAR_budget_alert_email` and attach the
  plan output to the PR.
- Require the summary to be exactly
  `9 to import / 4 to add / 0 to change / 2 to destroy`. The 2 destroys are
  the ECR lifecycle policies only - no ECR repository, log group, SNS topic or
  budget may show `forces replacement` or destroy.
- Require the owner's explicit approval.

## Operational notes

- Name plan files `*.tfplan` (e.g. `terraform plan -out=prod.tfplan`); they are
  gitignored and must never be committed.
- Rollback depth is bounded by the ECR lifecycle policy: each repository keeps
  only the last 10 tagged images, so a rollback can reach only an image still
  retained in ECR.
- The mail-failure alarm is tied to the literal log phrase `Mail send failed`
  emitted by `SmtpMailPortAdapter`: if either changes, update both together.
