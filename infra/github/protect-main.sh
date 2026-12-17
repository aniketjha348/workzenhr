#!/usr/bin/env bash
# Applies #17 branch protection to main (requires pull request, one approving
# review, CODEOWNERS review, the CI gate check, no force-push/delete).
#
# NOTE: GitHub only offers branch protection on private repositories on a paid
# plan (Pro/Team/Enterprise) or on public repositories. On a free private repo
# the API answers 403 "Upgrade to GitHub Pro or make this repository public".
# The repo-side half of #17 (CODEOWNERS + the merged-PR deploy gate in
# deploy.yml + the `CI gate` check in ci.yml) works on every plan; run this
# script once the repository is on a plan that supports protection rules.
#
# Usage (token needs repo admin):
#   GH_TOKEN=<admin token> ./infra/github/protect-main.sh
set -euo pipefail

REPO="${REPO:-aniketjha348/workzenhr}"
BRANCH="${BRANCH:-main}"

gh api -X PUT "repos/$REPO/branches/$BRANCH/protection" \
  -H "Accept: application/vnd.github+json" \
  --input - <<'JSON'
{
  "required_status_checks": {
    "strict": true,
    "contexts": ["CI gate"]
  },
  "enforce_admins": false,
  "required_pull_request_reviews": {
    "required_approving_review_count": 1,
    "dismiss_stale_reviews": true,
    "require_code_owner_reviews": true
  },
  "restrictions": null,
  "required_linear_history": true,
  "allow_force_pushes": false,
  "allow_deletions": false
}
JSON

echo "Branch protection applied to $REPO@$BRANCH (required check: CI gate)."
