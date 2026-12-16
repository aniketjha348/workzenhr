# Infrastructure layout (industry standard)

```
infra/
  docker/       Runtime containers: docker-compose stack + Caddy edge config
                (local/staging path; production runs on ECS)
  ecs/          ECS task definitions (live snapshots, deploy-ready shape:
                read-only fields stripped; secrets are ARNs into Secrets
                Manager — secret VALUES never live in this repo)
  iam/          IAM policy documents applied to the account
                (github-deploy-policy.json = the GitHub Actions deploy user)
  terraform/    IaC — placeholder until resources are codified (future)
deploy/
  deploy-ecs.sh Manual production deploy (same steps as the Deploy workflow)
```

## Environments

| Env | Where it runs | Config |
|---|---|---|
| Production | AWS ECS (`workzenhr-web`, `workzenhr-core`) behind ALB + ACM, ap-south-1 | `infra/ecs/*.json` |
| Local / staging | docker compose behind Caddy on :80 | `infra/docker/` (copy `.env.example` to `.env`) |

## How deploys work

1. **CI/CD (preferred):** push to `main` touching `frontend/` or `backend/`
   triggers `.github/workflows/deploy.yml` — builds both images, pushes to
   ECR (`workzenhr/core`, `workzenhr/web`), registers new task definitions
   from the live ones (image swapped), rolls both services, waits for stable.
2. **Manual:** run `deploy/deploy-ecs.sh` with AWS credentials configured
   locally (identical steps).

Credentials in CI come from repo secrets (`AWS_ACCESS_KEY_ID`,
`AWS_SECRET_ACCESS_KEY`, `AWS_REGION`) belonging to the least-privilege IAM
user `workzenhr-github-deploy` (policy in `iam/`). Never commit root
credentials or any secret values to this repo.

Rollback: re-deploy the previous task definition revision
(`aws ecs update-service --cluster workzenhr --service <svc> --task-definition <family>:<prev-rev>`).
