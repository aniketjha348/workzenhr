#!/usr/bin/env bash
# Production deploy to ECS -- the SINGLE implementation, used by both
# .github/workflows/deploy.yml (CI) and manual operators. The workflow only
# configures credentials and calls this script, so the two paths cannot drift.
#
# Usage:
#   ./deploy/deploy-ecs.sh [image-tag]     # default: java-<date>-manual
#
# Environment (all optional; production defaults):
#   REGISTRY                 ECR registry (040356032709.dkr.ecr.ap-south-1.amazonaws.com)
#   AWS_REGION               ap-south-1
#   CLUSTER                  workzenhr
#   NEXT_PUBLIC_BASE_DOMAIN  workzenhr.in (baked into the web image)
#   PLATFORM                 linux/arm64 (default). Graviton costs ~44% less per
#                            vCPU/GB-hour than x86 Fargate in ap-south-1; the
#                            task definitions are pinned to ARM64 to match.
#                            Set linux/amd64 only to roll back the architecture.
#   SKIP_BUILD=1             do not build/push images; roll the given tag as-is
#   ALLOW_DIRTY=1            allow a dirty working tree (emergency manual only)
#   WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY
#                            when set, injected into the core task definition's
#                            environment (MFA secret encryption at rest, #20)
#
# Requires: aws CLI (ECR push + ECS update rights), docker, jq.
# Rollback: update-service back to the previous revision printed at the end.
set -euo pipefail

REGISTRY="${REGISTRY:-040356032709.dkr.ecr.ap-south-1.amazonaws.com}"
AWS_REGION="${AWS_REGION:-ap-south-1}"
CLUSTER="${CLUSTER:-workzenhr}"
BASE_DOMAIN="${NEXT_PUBLIC_BASE_DOMAIN:-workzenhr.in}"
PLATFORM="${PLATFORM:-linux/arm64}"
TAG="${1:-java-$(date +%Y-%m-%d)-manual}"

if [[ "${ALLOW_DIRTY:-0}" != "1" ]] \
  && [[ -n "$(git status --porcelain --untracked-files=no 2>/dev/null || true)" ]]; then
  echo "error: working tree has uncommitted changes (ALLOW_DIRTY=1 to override)" >&2
  exit 1
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

if [[ "${SKIP_BUILD:-0}" != "1" ]]; then
  aws ecr get-login-password --region "$AWS_REGION" \
    | docker login --username AWS --password-stdin "$REGISTRY"
  docker buildx build --platform "$PLATFORM" --load \
    -t "$REGISTRY/workzenhr/core:$TAG" backend
  docker push "$REGISTRY/workzenhr/core:$TAG"
  docker buildx build --platform "$PLATFORM" --load \
    --build-arg NEXT_PUBLIC_BASE_DOMAIN="$BASE_DOMAIN" \
    --build-arg NEXT_PUBLIC_SITE_ORIGIN="${NEXT_PUBLIC_SITE_ORIGIN:-https://$BASE_DOMAIN}" \
    -t "$REGISTRY/workzenhr/web:$TAG" frontend
  docker push "$REGISTRY/workzenhr/web:$TAG"
fi

# Re-register a task definition from the LIVE one (AWS is authoritative for
# env/secrets/CPU/memory), swapping only the image - and, for the core
# family, upserting the TOTP encryption key when one is supplied.
roll() {
  local family="$1" service="$2" image="$3" architecture="$4"
  aws ecs describe-task-definition --task-definition "$family" \
    --query taskDefinition --output json > "$TMP_DIR/td.json"
  # Pin the task's CPU architecture to the image we just built. Without this
  # Fargate may schedule onto x86 and the ARM image fails at exec.
  jq --arg img "$image" --arg arch "$architecture" \
    'del(.taskDefinitionArn,.revision,.status,.requiresAttributes,.compatibilities,.registeredAt,.registeredBy,.deregisteredAt)
     | .containerDefinitions[0].image = $img
     | .runtimePlatform = {"cpuArchitecture": $arch, "operatingSystemFamily": "LINUX"}' "$TMP_DIR/td.json" > "$TMP_DIR/td-new.json"
  if [[ "$family" == "workzenhr-core" && -n "${WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY:-}" ]]; then
    jq --arg key "$WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY" \
      '.containerDefinitions[0].environment =
         (((.containerDefinitions[0].environment) // [])
           | map(select(.name != "WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY"))
           + [{"name": "WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY", "value": $key}])' \
      "$TMP_DIR/td-new.json" > "$TMP_DIR/td-key.json"
    mv "$TMP_DIR/td-key.json" "$TMP_DIR/td-new.json"
  fi
  local arn
  arn=$(aws ecs register-task-definition --cli-input-json "file://$TMP_DIR/td-new.json" \
    --query 'taskDefinition.taskDefinitionArn' --output text)
  aws ecs update-service --cluster "$CLUSTER" --service "$service" \
    --task-definition "$arn" --force-new-deployment > /dev/null
  echo "$service -> $arn"
}

# Task CPU architecture follows the image platform, so rolling back to
# PLATFORM=linux/amd64 re-pins both services to x86 Fargate in the same run.
case "$PLATFORM" in
  linux/arm64) TASK_ARCH="ARM64" ;;
  linux/amd64) TASK_ARCH="X86_64" ;;
  *) echo "error: unsupported PLATFORM '$PLATFORM' (use linux/arm64 or linux/amd64)" >&2; exit 1 ;;
esac

roll workzenhr-core workzenhr-core-java "$REGISTRY/workzenhr/core:$TAG" "$TASK_ARCH"
roll workzenhr-web workzenhr-web "$REGISTRY/workzenhr/web:$TAG" "$TASK_ARCH"

aws ecs wait services-stable --cluster "$CLUSTER" \
  --services workzenhr-core-java workzenhr-web

aws ecs describe-services --cluster "$CLUSTER" \
  --services workzenhr-core-java workzenhr-web \
  --query 'services[].{name:serviceName,taskDef:taskDefinition,rollout:deployments[0].rolloutState}' \
  --output table
