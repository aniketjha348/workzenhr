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

## How deploys work

1. **CI/CD (preferred):** push to `main` triggers `.github/workflows/ci.yml`;
   a successful CI run triggers `.github/workflows/deploy.yml`, which calls
   `deploy/deploy-ecs.sh` - builds both images, pushes to ECR
   (`workzenhr/core`, `workzenhr/web`), re-registers the live task definitions
   with the new image, rolls both services, waits for stability, then tags and
   releases the deployed commit (`deploy-<tag>`).
2. **Manual:** run `deploy/deploy-ecs.sh <tag>` with AWS credentials configured
   locally - the exact same script, so the two paths cannot drift (#27).

Credentials in CI come from repo secrets (`AWS_ACCESS_KEY_ID`,
`AWS_SECRET_ACCESS_KEY`, `AWS_REGION`) belonging to the least-privilege IAM
user `workzenhr-github-deploy` (policy in `iam/`). Never commit root
credentials or any secret values to this repo.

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

## OIDC migration (repo side ready, #18)

The deploy authenticates with static IAM-user keys unless the
`AWS_ROLE_ARN` secret is set - then `deploy.yml` assumes that role via GitHub
OIDC instead (no stored keys). Remaining AWS-console steps (need credentials
with IAM write access):

1. Create the OIDC provider `token.actions.githubusercontent.com`
   (audience `sts.amazonaws.com`) if absent.
2. Create role `workzenhr-github-deploy-oidc` with the trust policy in
   `iam/github-oidc-role-trust.json` and the permissions in
   `iam/github-deploy-policy.json`.
3. Set the `AWS_ROLE_ARN` repo secret to the role ARN; delete the static
   `AWS_ACCESS_KEY_ID`/`AWS_SECRET_ACCESS_KEY` secrets once a deploy passes.
