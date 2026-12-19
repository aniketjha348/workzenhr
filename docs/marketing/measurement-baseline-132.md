# Search Console baseline and conversion measurement — issue #132

## Baseline recorded from the issue context (2026-12-19)

Source: Google Search Console screenshots shared in issue #132.

| Signal | Observed value | Source | Interpretation |
| --- | --- | --- | --- |
| Sitemap status | Success | Search Console Sitemaps report | https://workzenhr.in/sitemap.xml was read successfully. |
| Discovered URLs | 11 | Sitemap report (last read 2026-12-18) | Discovery only — not the same as indexed pages. |
| Search clicks | 0 | Performance report, 16–17 Dec 2026 | Very short window; not a trend. |
| Indexed URL count | Not captured | Pages report | **Must be recorded manually in Search Console** before making indexing claims. |

After the next crawl, the sitemap should discover 24 URLs (11 existing + 6
landing pages + `/guides` + 6 articles). Record the new sitemap discovered count
and the Pages report indexed/excluded counts separately.

## What to record every week (repeatable process)

Run this on the same weekday each week and append a row to the log below.

1. **Search Console → Performance → Last 7 days**
   - Total impressions, clicks, CTR, average position.
   - Top 20 queries (query, impressions, clicks, CTR, position).
   - Top 10 pages.
   - Device split (mobile vs desktop).
   - Filter for India separately if global data is mixed.
2. **Search Console → Pages (Indexing)**
   - Indexed count, Not indexed count, and the top reason (Crawled – currently
     not indexed, Discovered – currently not indexed, Duplicate/alternate,
     Soft 404, Blocked by robots.txt, etc.).
   - Record discovered vs indexed separately. Never report sitemap discovery as
     indexing.
3. **Search Console → Sitemaps**
   - Sitemap status, last read date, discovered URLs count.
   - Confirm the count matches the deployed sitemap (currently expected 24).
4. **Search Console → Core Web Vitals / Mobile Usability**
   - Record any failing URLs and the metric group.
   - Cross-check with first-party `WebVitals` data
     (`POST /api/v1/public/vitals`: LCP, CLS, INP, FCP, TTFB) if available in
     backend logs/metrics.
5. **Conversion funnel (first-party)**
   - Demo requests completed per week.
   - Signups completed per week (workspace created).
   - Source of each conversion when available (referrer or campaign tag).
6. **Technical spot checks after any deploy**
   - `GET /robots.txt`, `GET /sitemap.xml`.
   - Spot-check status and canonical on the sitemap URLs.
   - Confirm `www` host redirects permanently to apex.
   - Confirm `/resources`, `/app`, `/login` still return `noindex` and are not in
     the sitemap.

## Weekly log template

| Week ending | Impressions | Clicks | CTR | Avg position | Indexed URLs | Discovered URLs | Demo requests | Signups | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-12-17 | — | 0 (16–17 Dec window) | — | — | Not captured — check GSC | 11 (sitemap, 18 Dec) | — | — | Baseline from issue screenshots. |
|  |  |  |  |  |  |  |  |  |  |
|  |  |  |  |  |  |  |  |  |  |

## Conversion measurement recommendation

The repository currently has **no third-party analytics or ad pixel script** and
ships a first-party Core Web Vitals beacon. Keep it that way unless a concrete
need appears.

Recommended lightweight, privacy-conscious approach:

1. **Primary search data:** Google Search Console only. It shows queries,
   impressions, clicks, CTR and indexing without adding client-side tracking.
   Export or record the weekly numbers above.
2. **Primary conversion data:** count completed demo requests and completed
   signups from the application's own database/reports per week. These are
   first-party events the product already records; no personal data needs to
   leave the system.
3. **Lightweight campaign attribution (optional):** add UTM parameters to
   links from directory profiles (`?utm_source=g2`, `?utm_medium=directory`,
   `?utm_campaign=launch`) and store only the referring source/campaign value on
   the signup/demo record. Avoid storing full URLs or personal data.
4. **If page-level analytics are required later:** choose a privacy-conscious,
   cookieless or consent-gated tool only after a DPDP review. Do not add
   third-party pixels by default, and never send employee or customer data
   outside the tenant.
5. **Do not** infer indexing from sitemap discovery; report Search Console
   Pages indexing data and sitemap discovered counts as separate metrics.

## Guardrail

Do not promise ranking positions, traffic levels, indexing timelines or
AI-search inclusion. Report only observed numbers with their source and date.
