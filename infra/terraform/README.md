# Terraform (future)

Production resources (ECS services, ALB, ECR, IAM, Secrets Manager) were
provisioned by hand/CLI and are documented by the snapshots in `../ecs/` and
`../iam/`. When IaC is adopted, codify them here:

- `modules/` — reusable pieces (service, ecr-repo, alb-listener-rule)
- `live/prod/` — root module for production (remote state in S3 + DynamoDB lock)
- Import existing resources first (`terraform import`); never recreate live
  resources from scratch.
