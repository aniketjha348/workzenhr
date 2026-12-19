# Changelog

All notable changes to WorkZenHR. Releases are anchored to git tags /
GitHub Releases created by the deploy workflow (`deploy-<image tag>`), so
this file summarizes intent while the releases record exactly what shipped.

## Unreleased

- Performance depth: stage-based review cycles launched from appraisal
  templates, 360 feedback with anonymity thresholds, calibration/9-box with
  forced distribution, hike recommendations routed to Payroll, PIP tracker
  and goal alignment cascade (#113)
- Expense depth: three-step claim wizard with inline policy warnings, receipt
  upload with inline preview for approvers/finance, per-category
  monthly/annual limits and a receipt-mandatory policy admin, claim status
  timeline, approval-stage display, payroll-inclusion hand-off on
  reimbursement, and bulk approve/reject with filter chips (#115)
- Engagement depth (#117): announcement attachments, read-vs-acknowledged
  counters, comments with moderation, reactions, scheduling and a shared
  custom-audience picker (department/location/designation) for announcements
  and polls; surveys/eNPS with question types, anonymity-thresholded results
  and a distribution chart; sidebar regrouped (the seven-item Workplace grab
  bag dissolved)
- First-run setup for new tenants: two-step signup (plan and company profile
  deferred to Billing / Settings), setup checklist extended to the
  shift/holiday calendar and salary structures, a two-step salary revision
  wizard, and primary actions on first-run empty states (#107)
- Recruitment pipeline depth: drag-and-drop kanban with audited stage moves,
  list fallback, requisitions that feed openings on approval, offer trail in
  the candidate dialog, multi-interviewer panels, candidate tags/talent pool/
  resume link and a hire-to-preboarding handoff (#112)
- Self-service forgot/reset password flow (tenant + platform console),
  single-use hashed tokens, session revocation on reset (#32)
- My Account page: profile, sign-in security, per-user theme preference,
  notification preferences (#49)
- Audit batch: auth rate limiting for verify-email/slug-check/workspace,
  stale javadoc + mojibake repair, biometric connector ignores (#22 #25 #29)
- Deploy hardening: one deploy implementation for CI and manual runs,
  release tagging, web container health check (#26 #27 #28)
- Repo identity: CHANGELOG, LICENSE (proprietary), aligned 0.2.1 versions,
  refreshed README/DIRECTORY_TREE (#24 #28)

## 0.2.1 - 2026-12-16

- SEO/technical search fixes on the marketing site (#31)
- UX/accessibility/security batch: skip links, focus management, legal
  pages, contrast fixes (#30 #33 #35 #38 #39 #40 #44 #46 #50)
- Payroll IA regrouped into 4 top-level areas with nested tabs (#36)
- Chart accessibility: labelled figures + data fallbacks (#37)
- Offline/flaky-network resilience: connectivity store, online-aware
  queries, transient-only retries (#34)
