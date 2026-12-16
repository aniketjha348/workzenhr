#!/usr/bin/env bash
# Manual production deploy — mirrors .github/workflows/deploy.yml.
# Usage:
#   ./deploy-ecs.sh [image-tag]        # default: java-<date>-manual
# Requires: aws CLI configured (profile with ECR push + ECS update rights),
#           docker, jq. Run from the repository root.
#
# What it does: build + push backend/frontend images to ECR, register new
# ECS task definitions from the live ones (image swapped only), roll both
# services, and wait for stability. Rollback = update-service back to the
# previous revision printed at the end.
set -euo pipefail

REGISTRY="${REGISTRY:-040356032709.dkr.ecr.ap-south-1.amazonaws.com}"
AWS_REGION="${AWS_REGION:-ap-south-1}"
TAG="${1:-java-$(date +%Y-%m-%d)-manual}"
CLUSTER="workzenhr"

aws ecr get-login-password --region "$AWS_REGION" \
  | docker login --username AWS --password-stdin "$REGISTRY"

docker build -t "$REGISTRY/workzenhr/core:$TAG" backend
docker push "$REGISTRY/workzenhr/core:$TAG"

docker build --build-arg NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in \
  -t "$REGISTRY/workzenhr/web:$TAG" frontend
docker push "$REGISTRY/workzenhr/web:$TAG"

roll() {
  local family="$1" service="$2" image="$3"
  aws ecs describe-task-definition --task-definition "$family" \
    --query taskDefinition --output json > /tmp/td.json
  jq --arg img "$image" \
    'del(.taskDefinitionArn,.revision,.status,.requiresAttributes,.compatibilities,.registeredAt,.registeredBy,.deregisteredAt)
     | .containerDefinitions[0].image = $img' /tmp/td.json > /tmp/td-new.json
  local arn
  arn=$(aws ecs register-task-definition --cli-input-json file:///tmp/td-new.json \
    --query 'taskDefinition.taskDefinitionArn' --output text)
  aws ecs update-service --cluster "$CLUSTER" --service "$service" \
    --task-definition "$arn" --force-new-deployment > /dev/null
  echo "$service -> $arn"
}

roll workzenhr-core workzenhr-core-java "$REGISTRY/workzenhr/core:$TAG"
roll workzenhr-web workzenhr-web "$REGISTRY/workzenhr/web:$TAG"

aws ecs wait services-stable --cluster "$CLUSTER" \
  --services workzenhr-core-java workzenhr-web

aws ecs describe-services --cluster "$CLUSTER" \
  --services workzenhr-core-java workzenhr-web \
  --query 'services[].{name:serviceName,taskDef:taskDefinition,rollout:deployments[0].rolloutState}' \
  --output table
