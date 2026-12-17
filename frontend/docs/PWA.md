# Mobile PWA surface (#67)

WorkZen HR is installable as a standalone PWA (`src/app/manifest.ts`:
`display: standalone`, `start_url: /`, `scope: /`, 192/512/maskable icons).
The manifest is served per-origin, so each tenant workspace
(`https://acme.workzenhr.in/`) installs with its own start URL, which the
proxy rewrites to the client app shell.

## Supported browsers

| Platform | Install | Notes |
|---|---|---|
| Android Chrome / Edge 100+ | Install prompt / "Add to Home screen" | Full service-worker + offline shell support |
| iOS / iPadOS Safari 16.4+ | Share → Add to Home Screen | Service worker supported; no install prompt API |
| Desktop Chrome / Edge / Firefox / Safari 16.4+ | Address-bar install (Chromium) | Same offline shell behaviour |

Older browsers without service-worker support still use the web app normally;
registration is progressive enhancement and silently skipped.

## What the service worker caches (`public/sw.js`)

- Same-origin hashed build assets (`/_next/static/*`) and public static files
  (icons, manifest, fonts, CSS) — cache-first, refreshed on deploy by a new
  cache version.
- The generic client app-shell HTML — network-first, cached under the visited
  URL and `/__app-shell`. The shell carries no user data: every screen fetches
  its data client-side from `/api`.

## What is never cached

- Any `/api/*` response (employee, payroll, bank, tax, identity — PII stays
  out of offline storage by default) and any cross-origin request.
- Any response marked `Cache-Control: private` or `no-store`.
- Non-GET requests: the worker does not intercept or queue mutations. An
  offline check-in, approval or payroll action fails loudly in the UI; it is
  never reported as saved.

## Update flow

`ServiceWorkerManager` (mounted in `AppRoot`) registers `/sw.js` in
production. When a new worker installs while an older one controls the page, a
persistent toast offers **Reload**; clicking it sends `SKIP_WAITING` and
reloads once the new worker takes control.

## Session boundaries

`clearClientCache()` (called on logout, session expiry and user/tenant
identity change) sends `CLEAR_CACHES` to the worker and deletes `wz-*`
Cache Storage entries, so the shell/static caches never outlive a session.

## Web Push — deliberately deferred

Web Push is **not** implemented yet. Per the issue's own recommended scope it
must wait for server-side subscription management, consent capture,
revocation and delivery policy. Nothing in the client asks for notification
permission or registers a push subscription, so tenant policy/consent is
respected by construction until that backend exists.

## Verification

- Unit tests load the shipped `public/sw.js` and cover the caching policy,
  API/mutation pass-through, offline shell fallback and cache clearing
  (`tests/shared/pwa/service-worker.test.ts`).
- Browser E2E (`tests/e2e/`) runs against the production standalone build in
  desktop and mobile viewports.
