#!/usr/bin/env bash
# Creates the GitHub OIDC provider + repo-scoped deploy role for #18.
#
# Idempotent: re-running updates the trust policy and inline permissions.
# Requires AWS credentials with IAM write access (never run with root keys).
#
#   ./infra/iam/setup-github-oidc.sh
#
# Afterwards set the repo secret the deploy workflow reads:
#   gh secret set AWS_ROLE_ARN -b "arn:aws:iam::<account>:role/workzenhr-github-deploy-oidc"
# and delete the static deploy-user keys:
#   gh secret delete AWS_ACCESS_KEY_ID
#   gh secret delete AWS_SECRET_ACCESS_KEY
set -euo pipefail

REPO="${REPO:-aniketjha348/workzenhr}"
ROLE_NAME="${ROLE_NAME:-workzenhr-github-deploy-oidc}"
ACCOUNT_ID="${ACCOUNT_ID:-$(aws sts get-caller-identity --query Account --output text)}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROVIDER_ARN="arn:aws:iam::${ACCOUNT_ID}:oidc-provider/token.actions.githubusercontent.com"
TRUST_FILE="$SCRIPT_DIR/github-oidc-role-trust.json"
POLICY_FILE="$SCRIPT_DIR/github-deploy-policy.json"

if [[ ! -f "$TRUST_FILE" || ! -f "$POLICY_FILE" ]]; then
  echo "error: missing $TRUST_FILE or $POLICY_FILE" >&2
  exit 1
fi

# The trust policy names the account id; substitute the real one if it differs.
TRUST_DOC="$(sed "s/040356032709/${ACCOUNT_ID}/g" "$TRUST_FILE")"
POLICY_DOC="$(sed "s/040356032709/${ACCOUNT_ID}/g" "$POLICY_FILE")"

if aws iam get-open-id-connect-provider --open-id-connect-provider-arn "$PROVIDER_ARN" >/dev/null 2>&1; then
  echo "OIDC provider already exists: $PROVIDER_ARN"
else
  echo "Creating OIDC provider: $PROVIDER_ARN"
  # GitHub's documented OIDC CA thumbprint; AWS also validates the root CA
  # directly, so this list only matters for older AWS partitions.
  aws iam create-open-id-connect-provider \
    --url https://token.actions.githubusercontent.com \
    --client-id-list sts.amazonaws.com \
    --thumbprint-list 6938fd4d98bab03faadb97b34396831e3780aea1 >/dev/null
fi

if aws iam get-role --role-name "$ROLE_NAME" >/dev/null 2>&1; then
  echo "Updating trust policy on role: $ROLE_NAME"
  aws iam update-assume-role-policy --role-name "$ROLE_NAME" --policy-document "$TRUST_DOC"
else
  echo "Creating role: $ROLE_NAME (repo $REPO)"
  aws iam create-role \
    --role-name "$ROLE_NAME" \
    --assume-role-policy-document "$TRUST_DOC" \
    --max-session-duration 3600 \
    --description "GitHub Actions OIDC deploy role for $REPO (#18)" >/dev/null
fi

echo "Applying least-privilege deploy policy: $POLICY_FILE"
aws iam put-role-policy \
  --role-name "$ROLE_NAME" \
  --policy-name workzenhr-github-deploy \
  --policy-document "$POLICY_DOC"

ROLE_ARN="arn:aws:iam::${ACCOUNT_ID}:role/${ROLE_NAME}"
cat <<EOF

Done. Role ARN: ${ROLE_ARN}

Set it as the repo secret and remove the static keys:
  gh secret set AWS_ROLE_ARN -b "${ROLE_ARN}"
  gh secret delete AWS_ACCESS_KEY_ID || true
  gh secret delete AWS_SECRET_ACCESS_KEY || true

The old IAM user workzenhr-github-deploy can then be deleted (its access keys
are unusable once the secrets above are gone).
EOF
