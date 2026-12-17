#!/usr/bin/env bash
# Refresh the committed ECS task-definition snapshots from the live services.
#
# AWS is the SOURCE OF TRUTH (deploy.yml re-registers from the live
# definition); infra/ecs/*.json are read-only reference snapshots kept for
# review and diffing - never deploy inputs. Run this after any manual change
# to the live task definitions so the repo copies stop drifting (#26).
#
# The TOTP encryption key is injected as a plaintext environment variable
# (#20), so its value is redacted here - a real key must never reach git.
#
# Usage: ./infra/ecs/refresh-task-defs.sh   (requires aws CLI credentials)
set -euo pipefail

OUT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

refresh() {
  local family="$1" file="$2"
  aws ecs describe-task-definition --task-definition "$family" --query taskDefinition --output json \
    | jq 'del(.taskDefinitionArn,.revision,.status,.requiresAttributes,.compatibilities,.registeredAt,.registeredBy,.deregisteredAt)
          | if .containerDefinitions[0].environment then
              .containerDefinitions[0].environment |= map(
                if .name == "WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY" then .value = "<redacted - injected by deploy>" else . end)
            else . end' > "$OUT_DIR/$file"
  echo "refreshed $OUT_DIR/$file"
}

refresh workzenhr-core workzenhr-core.json
refresh workzenhr-web workzenhr-web.json
