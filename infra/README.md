# Infrastructure layout (industry standard)

```
infra/
  docker/       Runtime containers: docker-compose stack + Caddy edge config
                (local/staging path; production runs on ECS)
  ecs/          ECS task-definition SNAPSHOTS (reference only - AWS is the
                source of truth; refresh-task-defs.sh re-syncs them; secret
                VALUES are never committed, only Secrets Manager ARNs)
  iam/          IAM policy documents applied to the account
                (github-deploy-policy.json = the GitHub Actions deploy user)
  terraform/    IaC - placeholder until resources are codified (future)
deploy/
  deploy-ecs.sh THE deploy implementation (CI calls it; manual runs use it too)
```

## Environments

| Env | Where it runs | Config |
|---|---|---|
| Production | AWS ECS (`workzenhr-web`, `workzenhr-core`) behind ALB + ACM, ap-south-1 | live task definitions in AWS |
| Local / staging | docker compose behind Caddy on :80 | `infra/docker/` (copy `.env.example` to `.env`) |

Local compose also runs **Mailpit** (SMTP :1025, inbox UI http://127.0.0.1:8025)
and points the backend's mail settings at it by default, so signup/login
verification and password-reset emails are readable locally without an
external SMTP account. To send real email, override the `WORKZENHR_MAIL_*`
variables with your relay's host/port/credentials (see `.env.example`).

## How deploys work

1. **CI/CD (preferred):** push to `main` triggers `.github/workflows/ci.yml`;
   a successful CI run triggers `.github/workflows/deploy.yml`, which calls
   `deploy/deploy-ecs.sh` - builds both images, pushes to ECR
   (`workzenhr/core`, `workzenhr/web`), re-registers the live task definitions
   with the new image, rolls both services, waits for stability, then tags and
   releases the deployed commit (`deploy-<tag>`).
2. **Manual:** run `deploy/deploy-ecs.sh <tag>` with AWS credentials configured
   locally - the exact same script, so the two paths cannot drift (#27).

CI authenticates with GitHub OIDC (#18): when `AWS_ROLE_ARN` is set,
`deploy.yml` assumes the repo-scoped IAM role (trust policy
`iam/github-oidc-role-trust.json`, least-privilege permissions
`iam/github-deploy-policy.json`) and ignores any static keys. Until that role
is provisioned, the existing `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY`
secrets act as a transitional fallback with a workflow warning; if neither
credential path is configured the deploy fails before anything runs. Never
commit root credentials or any secret values to this repo.

`deploy.yml` also has a release gate (#17): automatic deploys only run when
the deployed commit belongs to a merged pull request into `main`, and the job
targets the `production` GitHub environment.

`WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY` is a required repo secret (#20): the
deploy injects it into the core task definition and the backend refuses to
boot in prod without it. It is redacted by `refresh-task-defs.sh`.

Rollback: re-deploy the previous task definition revision
(`aws ecs update-service --cluster workzenhr --service <svc> --task-definition <family>:<prev-rev>`).

## Task-definition snapshots

`ecs/*.json` are point-in-time copies for review - the deploy never reads
them. After a manual change in AWS, run `./infra/ecs/refresh-task-defs.sh`
(needs AWS credentials) to update them. See section "Task-definition
snapshots" in the audit notes of the linked issues.

## OIDC deploy role (#18)

`deploy.yml` prefers `AWS_ROLE_ARN` via GitHub OIDC and only falls back to the
existing static keys (with a warning) while the role is not yet provisioned.
One command creates/updates the OIDC provider, the repo-scoped role
(`workzenhr-github-deploy-oidc`) and its inline least-privilege policy
(ECS `UpdateService`/`DescribeServices` scoped to the two services, region
condition on the wildcard task-definition statement, ECR/PassRole scoped):

```bash
./infra/iam/setup-github-oidc.sh
gh secret set AWS_ROLE_ARN -b "arn:aws:iam::040356032709:role/workzenhr-github-deploy-oidc"
gh secret delete AWS_ACCESS_KEY_ID
gh secret delete AWS_SECRET_ACCESS_KEY
```

After a successful deploy, delete the old IAM user `workzenhr-github-deploy`.

## Release protection (#17)

- `.github/CODEOWNERS` routes review for `frontend/`, `backend/`, `infra/`,
  `deploy/` and `.github/`.
- `deploy.yml` refuses automatic deploys whose commit is not part of a merged
  pull request into `main` (a direct push cannot roll production); manual
  `workflow_dispatch` is the operator override.
- `ci.yml` exposes one stable `CI gate` check (all path-filtered jobs rolled
  up) so branch protection can require it.
- `infra/github/protect-main.sh` applies branch protection (PR + 1 review +
  CODEOWNERS + `CI gate`, no force-push/delete). GitHub only offers branch
  protection on private repos with a paid plan (or public repos), so on the
  current free private repo the API returns 403 - the repo-side gate above and
  the `production` environment are what enforce review today. Run the script
  when the repo moves to a plan that supports protection rules.
