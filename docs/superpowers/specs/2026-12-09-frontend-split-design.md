# Frontend Split Design: marketing · app · platform

Status: proposed · 2026-12-09 (rev 2 - independent-projects model, erp-saas pattern)

## Intent and why

Aaj ka frontend ek hi Next.js app hai: ek route (`/`) + hash router jo teen
surfaces switch karta hai (`#/` marketing, `#/admin/*` platform console,
`#/app/*` tenant HRMS). Har surface pehle se lazily code-split module hai
(`MarketingApp`, `PlatformApp`, `TenantApp`), lekin sab ek hi build, ek hi
deploy, ek hi port me jeete hain.

Goal: inko **3 completely independent projects** me todna - exactly jaise
`D:\devops\erp saas` me hai (har folder apna repo: apna `package.json`, apna
lockfile, apna `node_modules`, apna `Dockerfile`, apna deploy, apna port) -
aur shared code `packages/` se dependency ke roop me aaye (wahan
`erp-ui-package` ki tarah git dependency).

## Goals

- Repo root par 3 fully independent Next apps: `marketing/`, `app/`,
  `platform/` - har ek: apna `package.json`, apna lockfile, apna
  `node_modules`, apna port, apna `next build`, apna `Dockerfile`.
- `packages/` me shared code: `ui/` (`@workzen/ui`) aur `shared/`
  (`@workzen/shared`) - apps inhe dependency ki tarah install karte hain
  (dev me `file:`, remote hone par `git+https://...`).
- **Zero behavior change** in the split: hash router waisa hi rahega, bas
  har app me sirf apna surface.
- Har migration phase ke baad working build (incremental, big-bang nahi).

## Non-goals

- Native Next.js file-based routing (hash router abhi rahega - future work).
- Backend (Spring Boot) me koi change.
- Auth flow ka redesign.
- Marketing SEO/SSR ka kaam (split ke baad separate project).

## Anti-goals (what makes this a failure)

- Ek app dusre app ko import kare.
- Shared UI teen jagah duplicate ho.
- Shared code ki copy app ke andar paste ho (single source `packages/` rahe).
- Big-bang move jo build tod de aur recovery mushkil ho.

## Constraints

- Pattern reference: `D:\devops\erp saas` - flat root folders, har folder
  independent project (own .git, package.json, lockfile, Dockerfile,
  docker-compose, .github, docs).
- Next 16, React 19, TypeScript 5.9, Tailwind 4.
- Windows host (case-sensitivity/import path ka dhyan).
- Backend contract `/api/v1/...` waisa hi rahega; har app ke deploy block me
  `/api/*` backend ko jayega.
- Root `D:\workzenhr` filhal git repo nahi hai; per-folder `git init` user ka
  call hai (design sirf files structure deta hai).

## Approaches

### A. App ka location

| Option | Trade-off |
|---|---|
| `frontend/apps/*` (monorepo convention) | Standard tooling default |
| **`marketing/ app/ platform/` at repo root (PICKED - user)** | Flat, obvious, har app `backend/` ke barabar; erp-saas jaisa |

### B. Split ka nature

| Option | Trade-off |
|---|---|
| **A. Pure move (PICKED)** | Har app hash-router shell rakhta hai, sirf apna surface. Zero behavior change, build-safe. |
| B. Split + native routes ek saath | Better routing/SEO, lekin do bade risky changes ek waqt me. |

Pehle split, phir routing modernization.

### C. Shared code strategy

| Option | Trade-off |
|---|---|
| Bun/npm workspaces (single root lockfile) | Hoisting, ek lock; lekin folders "independent" nahi rehte |
| **Fully independent projects + shared package as dependency (PICKED - user, erp-saas pattern)** | Har folder sach me independent: own lockfile, node_modules, deploy; shared package `file:`/`git+https` se aata hai |

Shared package install karne ke do modes:

- **Dev (abhi)**: `"@workzen/ui": "file:../packages/ui"` - local changes turant
  dikhte hain, bina push ke.
- **Prod/remote (baad me)**: `"@workzen/ui": "git+https://<repo>.git"` - jaise
  erp saas me `@erp/common` hai.

## Final structure

```
D:\workzenhr\
  backend/                Spring Boot (untouched)
  marketing/              independent Next project - port 3000
    .git/ package.json bun.lock node_modules/ Dockerfile .github/ docs/
  app/                    independent Next project - port 3001 (tenant HRMS)
  platform/               independent Next project - port 3002 (super-admin)
  packages/
    ui/                   @workzen/ui     - components/ui + components/shared
    shared/               @workzen/shared - utils, types, middleware, permissions,
                                             tenant, constants, config/app, auth session
  deploy/                 umbrella docker-compose + Caddy (3 frontend services)
  docs/
```

Koi root `package.json` / root lockfile nahi - har project apna khud manage
karta hai. `packages/ui` aur `packages/shared` bhi apne `package.json` ke saath
installable packages hain (khud ka repo ban sakta hai).

Ports: `marketing` 3000, `app` 3001, `platform` 3002 (my call; per-app
`dev` script me badalna easy).

## Kya kahan jayega

| Abhi (`frontend/src/…`) | Naya ghar |
|---|---|
| `modules/marketing/**` | `marketing/src/modules/marketing` + marketing public assets |
| `modules/platform-admin/**`, platform login | `platform/src/…` |
| `modules/auth/**` (tenant login pages), `modules/tenant-workspace/**`, HRMS modules (employees, payroll, attendance, leave, recruitment, approvals, assets, billing, communications, documents, expenses, lifecycle, notifications, performance, reports, settings) | `app/src/…` |
| `modules/auth/**` (signup pages - signup surface apex-only hai) | `marketing/src/…` (my call: zero behavior change) |
| `modules/auth/**` (session store, api client, shared auth screens) | `packages/shared` |
| `components/ui/**`, `components/shared/**` | `packages/ui` |
| `shared/**`, `config/app.ts` | `packages/shared` |
| `components/layout/router*.tsx` | `packages/shared` (har app same router use kare); app shell per app |
| `components/layout/AppRoot.tsx`, `lazy-pages.ts` | Har app me apna chhota shell (sirf apne surfaces) |
| tsconfig / eslint / tailwind base | Har app me copy (independent); optional template `packages/shared/config` |
| `public/**` | App-specific assets split; shared favicon/icons package me |

Auth session store (`modules/auth/services/session-store.client`) dono `app`
aur `platform` use karte hain, isliye wo `packages/shared/auth` me jayega -
`modules/auth` ke pages apne apne app me rahenge.

## Dependency rules

- Apps sirf `@workzen/ui` / `@workzen/shared` import karte hain; kabhi ek
  dusre ko nahi.
- `packages/ui` sirf `packages/shared` par depend karta hai.
- `packages/shared` kisi bhi app/UI package ko import nahi karta.
- Rule per-app eslint import boundary se enforce hogi.

## Router per app

Har app apna `AppRoot`-equivalent shell rakhta hai:

- `marketing`: `MarketingApp` + demo/careers lazy pages (hash anchor sections).
- `app`: tenant login/signup + `TenantApp`.
- `platform`: platform login + `PlatformApp`.

`parseHostTopology` ka logic per app simplify hoga (my call):

- `marketing`: sirf apex + `www` valid (baaki host par configured URL par redirect).
- `platform`: sirf `platform.<base>` (own auth boundary).
- `app`: `{slug}.<base>` + verified custom domains - **tenant host binding
  logic poora app me hi rahega** (yehi wo app hai jise iski zaroorat hai).

Cross-host redirects deployment (Caddy) aur per-app entry check me chale jayenge.
Marketing CTAs signup ke liye same-host relative rahenge (signup apex par hi hai);
login links `{slug}.<base>` par absolute honge - jaise aaj.

## Deployment

Har app ka apna `Dockerfile` (Next standalone output). `deploy/docker-compose.yml`
umbrella ke roop me: 3 frontend services (marketing:3000, app:3001,
platform:3002) + backend + postgres + redis + caddy.

Caddy: subdomain-based routing. Host topology **existing behavior preserve karti hai**
(`host-topology.ts` se verified):

```
workzenhr.com, www.workzenhr.com → marketing:3000    (apex - marketing + signup entry)
platform.workzenhr.com          → platform:3002   (+ /api/* → backend:8080)
*.workzenhr.com                 → app:3001        (+ /api/* → backend:8080)  wildcard tenant
custom tenant domains           → app:3001        (per-domain certs)
```

`platform` hi console label hai - `admin` alias deliberately nahi hai.
`{slug}.<base>` tenant workspaces wildcard DNS/TLS maangte hain; `app` label
reserved nahi hai isliye `app.<base>` dedicated host ki jagah wildcard model
preserve kiya gaya hai.

CI: har app ke apne workflow (uske folder ke andar `.github/`, erp-saas
pattern) - typecheck, lint, build.

## Migration phases (incremental, har phase ke baad green build)

1. **Phase 0 - Skeletons**: `packages/ui`, `packages/shared` ke package.json +
   tsconfig; teeno app folders ke initial Next skeleton (apna port). Code move
   nahi; `frontend/` jaisa hai waisa chalega.
2. **Phase 1 - Packages extract**: shared code `packages/` me move; `frontend/`
   se imports rewrite karke `@workzen/ui|shared` se lo (frontend transitional
   consumer - `file:` dep). Build green.
3. **Phase 2 - `marketing/`**: marketing module + assets move; port 3000 par
   chale. Dockerfile + deploy target.
4. **Phase 3 - `platform/`**: platform-admin + platform login move; session
   store shared package se. Port 3002.
5. **Phase 4 - `app/`**: baaki sab move. Port 3001.
6. **Phase 5 - Cleanup**: purana `frontend/` shell delete (jab teeno verified),
   deploy compose/Caddy update, per-app CI, README + DIRECTORY_TREE update,
   har folder me git init (user confirm kare).

Har phase ke exit criteria: us app ka `install`, `typecheck`, `lint`, `build`
pass + moved pages ka manual smoke test.

Traffic rollout (my call): migration ke dauran purana `frontend/` hi saara
traffic serve karta rahega (3000). Naye apps verification ke liye temporary
ports par chalenge (`marketing` 3100, `platform` 3102, `app` 3101) aur koi
Caddy cutover nahi hoga jab tak Phase 5 me teeno verified na hon. Rollback =
purana frontend untouched hai; cutover ek hi jagah hota hai.

## Risks and mitigations

| Risk | Mitigation |
|---|---|
| Import rewrite across ~20 modules me mistakes | Codemod + per-phase `tsc --noEmit`; chhote phases |
| Auth session shared karne me circular dep | Direction rule: shared kabhi app ko import nahi karta |
| Hidden cross-module imports (platform-admin → billing types, auth session) | Recon done; phase se pehle grep-based dependency map |
| `file:` dependency install/copy issues (Windows, Next transpile) | `transpilePackages: ["@workzen/ui", "@workzen/shared"]` next config me |
| Har app ka alag lockfile drift | Same versions initially (existing frontend lock se); per-app install |
| Windows path / case issues | Import paths lowercase, relative moves script se |
| `.next`/cache stale artifacts move ho jayein | Sirf tracked source move; build dirs delete |
| Shared package ka git URL abhi nahi hai | Filhal `file:`; repos banne par `git+https://` par switch |

## Open items / builder discretion

- **Git/repo topology - USER DECISION pending**: root `D:\workzenhr` filhal
  non-git hai. Do options: (a) ek root repo jisme sab folders, ya
  (b) erp-saas jaisa har folder ka apna `.git` + `.github`. Ye CI plan,
  `file:` vs `git+https` package consumption aur Docker build context decide
  karta hai.
- Exact Caddy domain names (workzenhr.com subdomains) - `.env.example` ke
  variables se aayenge.
- `packages/ui` me `components/shared` ke kuch app-specific items (jaise
  `ThemeToggle`) ka final classification - builder verify karega imports ke saath.
- Per-app CI YAML ka exact form - implementation plan me.
- `git init` per folder - git topology decision ke baad.
