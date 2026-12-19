# SEO technical audit — issue #132

Audit date: 2026-12-19
Production origin: https://workzenhr.in
Scope: the 11 sitemap URLs discovered in Google Search Console on 2026-12-18,
plus robots.txt, sitemap.xml, host/redirect variants and private/SPA routes.

> Discovery in Search Console is not indexing. Actual indexed/excluded counts
> must be checked in the Search Console Pages report before making indexing
> claims.

## Production URL audit

Checked with HTTP requests against https://workzenhr.in on 2026-12-19.
All pages are server-rendered HTML; all return `200` with a matching canonical,
`<title>`, meta description and Open Graph tags. No `robots: noindex` meta was
present on these public pages.

| URL | HTTP | Canonical | Title/H1 | Structured data | Notes |
| --- | --- | --- | --- | --- | --- |
| `/` | 200 | `https://workzenhr.in` | Present | Organization, WebSite, SoftwareApplication, ContactPoint | FAQ content had no FAQPage JSON-LD in production → fixed in source (`FaqJsonLd` added). |
| `/hrms-software` | 200 | self | Present | BreadcrumbList, Organization, WebSite, SoftwareApplication | FAQPage JSON-LD added in source. |
| `/payroll-software-india` | 200 | self | Present | BreadcrumbList, Organization, WebSite, SoftwareApplication | FAQPage JSON-LD added in source. |
| `/pricing` | 200 | self | Present | BreadcrumbList, Organization, WebSite, SoftwareApplication | FAQPage JSON-LD added in source. |
| `/about` | 200 | self | Present | AboutPage, BreadcrumbList | OK. |
| `/contact` | 200 | self | Present | ContactPage, BreadcrumbList | OK. |
| `/evidence` | 200 | self | Present | WebPage, BreadcrumbList | OK. |
| `/privacy` | 200 | self | Present | Organization, WebSite, SoftwareApplication | OK (legal page). |
| `/terms` | 200 | self | Present | Organization, WebSite, SoftwareApplication | OK (legal page). |
| `/security` | 200 | self | Present | Organization, WebSite, SoftwareApplication | OK (legal page). |
| `/dpa` | 200 | self | Present | Organization, WebSite, SoftwareApplication | OK (legal page). |

Additional checks:

| Check | Production result | Severity | Recommendation / fix |
| --- | --- | --- | --- |
| `https://workzenhr.in/robots.txt` | 200, `text/plain`, sitemap + host directives correct | — | Keep. Source now also lists the new landing routes and `/guides` as allowed. |
| `https://workzenhr.in/sitemap.xml` | 200, `application/xml`, 11 URLs, all on apex origin | — | Source sitemap now includes 6 landing pages, `/guides` and 6 guide articles (24 URLs). Verify after deploy. |
| `http://workzenhr.in/` | Redirects to `https://workzenhr.in/` | — | OK. |
| `https://www.workzenhr.in/` | **200 duplicate HTML** with canonical to apex | Medium | Canonical already pointed to apex, but the duplicate still serves a 200. Added a permanent host redirect in `frontend/next.config.ts`; verify after deploy that it returns 301/308. |
| `/hrms-software/` (trailing slash) | Resolves to `/hrms-software` | — | Consistent non-trailing-slash canonical policy; keep. |
| `/resources` | 200 SPA shell, `noindex, nofollow` | — | Intentionally disallowed in robots and excluded from sitemap; do not publish articles there. `/guides` is the public content section. |
| `/app`, `/login` | 200 SPA shell, `noindex, nofollow` | — | Correct; authenticated/SPA surfaces stay out of the index. |
| `/not-a-real-page-xyz` | **404** with `noindex` | — | Soft-404 gate works. |
| Mobile/performance | Responsive server-rendered marketing pages; root `WebVitals` beacons LCP/CLS/INP/FCP/TTFB to `/api/v1/public/vitals` | Low | Use field data over time; no Core Web Vitals regression observed in this source audit (no Lighthouse lab run in this environment). Images use existing icon/social assets; no new raster images were added by this change. |

## Source-level findings fixed in this change

1. **FAQPage JSON-LD was missing** even though the FAQ copy is visible and the
   FAQ data file claimed it was mirrored into JSON-LD. Added `FaqJsonLd` on
   `/`, `/hrms-software`, `/payroll-software-india`, `/pricing`, the six new
   landing pages and every guide. Schema matches visible content only.
2. **Canonical host duplicate (`www`)** served 200 with the same HTML. Added a
   permanent host redirect in `next.config.ts`.
3. **No editorial section.** Added server-rendered `/guides` index and
   `/guides/[slug]` articles with Article + BreadcrumbList + FAQPage JSON-LD,
   canonical metadata, Open Graph article metadata, internal links and sitemap
   entries. `/resources` remains the SPA anchor and is still disallowed.
4. **No distinct mid-funnel landing pages.** Added six search-intent pages,
   each with unique title/description/H1, substantive body copy, visible FAQs,
   pricing context and contextual internal links to the pillar pages.
5. **Internal discovery.** LandingShell header/footer and the marketing footer
   now link to `/guides` and the new landing pages using crawlable anchors.
6. **llms.txt** now lists the new public URLs (still not treated as a Google
   ranking requirement).

## Severity summary

| Severity | Count | Status |
| --- | --- | --- |
| High | 0 | — |
| Medium | 1 (`www` duplicate host) | Code fix added; production verification pending deploy. |
| Low | 1 (missing FAQPage JSON-LD on pages with visible FAQs) | Fixed in source. |
| Content/architecture gap | 2 (no guides/blog section, no mid-funnel landing pages) | Implemented in source; deploy pending. |

## Verification still required in production after deploy

- Re-check `https://www.workzenhr.in/` returns a permanent redirect to apex.
- Re-check sitemap lists 24 URLs and every URL returns 200 with self-canonical.
- Validate JSON-LD (Rich Results Test / Schema Markup Validator) on `/`,
  `/guides`, one landing page and one article.
- Confirm Search Console Pages report after recrawl; do not equate sitemap
  discovery with indexing.
