# Restore Homepage Visual Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Home page (`frontend/src/app/page.tsx`) dikhe bilkul purane visual jaisa (Navbar, Hero+HeroPreview, Features, DashboardPreview, Industries, Pricing toggle, FAQ accordion, Footer) bina SEO kharab kiye.

**Architecture:** Purane sections ko client islands ki tarah server page ke andar render karo — Next.js unko pehli HTML mein SSR karta hai, isliye headings/text/prices crawler ko milte hain. Metadata/canonical/OG, robots, sitemap, `/spa` entry, proxy — sab as-is. Purane sections ka custom `navigate()` (pushState + popstate dispatch) `/spa` context mein AppRoot sunta hai; server home par ek chhota bridge usi popstate ko pakad kar Next router.push karega, takki Book now/demo bina full reload khule aur Back par home cache se wapas aaye (flash khatam).

**Tech Stack:** Next.js 16.5 App Router, React server/client components, next-themes, framer-motion (MotionConfig), @tanstack/react-query (sirf /spa path par).

**Spec:** User-approved design (chat, 2026-12-17): pura visual retain, SEO retain.

## Global Constraints

- `frontend/src/app/page.tsx` ki `metadata` export bilkul same rahegi (title/description/canonical/OG).
- `getPlans()` server fetch (revalidate 300, fallback) same rahega; uska result Pricing ko prop jayega.
- Parallel session ke modified files mat chhedna: `components/layout/AppRoot.tsx`, `RouterLink.client.tsx`, `lazy-pages.ts`, `router-core.client.ts`, `router-history.client.ts`, backend auth files. Sections (`Navbar/Hero/Footer/Faq/FinalCta`) bhi unchanged — bridge unke existing navigate()/Link ko kaam karayega.
- `/spa` wala purana rasta (MarketingApp) bilkul same chalna chahiye — Pricing bina prop ke query path par rahega.
- LandingShell/LandingSections dusre pages (`/hrms-software` etc.) ke liye as-is; sirf home unhe use karna band karega.

## Review Focus

- No-JS par framer-motion wale sections opacity-0 hooks ke saath SSR honge — text HTML mein hoga (SEO OK), lekin bina JS ke visual hidden rahega. Google JS render karta hai; AI crawlers raw HTML padhte hain.
- Bridge: browser Back par pathname `/` ho to kuchh na kare (Next khud cache se home restore karega), warna loop/flash aayega.
- Hydration mismatch: Navbar ka session store SSR par null hai; client initial bhi null hi rahega jab tak bootstrap na ho (home par bootstrap nahi chalta, isliye "Open workspace" home par nahi dikhega — purane SPA jaisa nahi, acceptable).
- Pricing SSR mein server wale live prices hone chahiye, fallback nahi — verify build HTML grep se.
- `/demo` aur `/signup` SPA rewrite routes hain (`/spa` destination); Link/navigate se client navigation RSC fetch karega — build-time par sirf HTML check hoga, browser back-flash manual verify chahiye.

---

### Task 1: Pricing ko server plans accept karne layak banao

**Files:**
- Modify: `frontend/src/modules/marketing/ui/sections/Pricing.tsx:18-37,168-180`

**Interfaces:**
- Produces: `Pricing({ initialPlans }: { initialPlans?: MarketingPlan[] })` — prop mille to bina useQuery ke view, na mille to purana query path.
- Consumes: `MarketingPlan`, `FALLBACK_PLANS`, `PLAN_ORDER`, `normalizePlan`, `planQuote` (pricing-plan-data, existing).

- [ ] `PricingView({ plans }: { plans: MarketingPlan[] })` internal component banao jisme cycle/seats state + saara JSX hai; plans sorted (PLAN_ORDER) yahin useMemo mein.
- [ ] `PricingWithQuery` internal component banao jo existing useQuery + rows normalize + fallback wala logic rakhe, phir `<PricingView plans={plans} />`.
- [ ] Exported `Pricing` wrapper: `initialPlans` diya ho to `<PricingView plans={initialPlans} />`, warna `<PricingWithQuery />`.
- [ ] CTA navigate() same rakho (bridge sambhalega).

### Task 2: HomeSpaBridge client component

**Files:**
- Create: `frontend/src/modules/marketing/ui/landing/HomeSpaBridge.client.tsx`

**Interfaces:**
- Produces: `HomeSpaBridge()` — null render; popstate par agar pathname `/` nahi hai to `router.push(pathname + search)`.

- [ ] Component banao: `useRouter` from next/navigation, useEffect mein popstate listener, pathname `/` guard, cleanup removeEventListener.
- [ ] Comment mein reason likho: purane sections custom navigate() (pushState+popstate) use karte hain jo /spa mein AppRoot sunta hai; server home par yahan Next navigation mein badlo.

### Task 3: page.tsx mein purane sections lago

**Files:**
- Modify: `frontend/src/app/page.tsx` (poora JSX return hissa; metadata + getPlans unchanged)

**Interfaces:**
- Consumes: sections `Navbar, Hero, Features, DashboardPreview, Industries, Pricing, Faq, Footer`; `MotionConfig`; `ThemeProvider`; `HomeSpaBridge`; `getPlans()` result `plans: MarketingPlan[]`.

- [ ] Imports badlo: LandingSections hatao, sections import karo, `ThemeProvider` from next-themes, `MotionConfig` from framer-motion.
- [ ] Return: `<ThemeProvider attribute="class" defaultTheme="light" enableSystem disableTransitionOnChange><MotionConfig reducedMotion="user"><HomeSpaBridge /><div flex col min-h-screen> skip-link + <Navbar/> + <main id="main-content"> Hero/Features/DashboardPreview/Industries/<Pricing initialPlans={plans}/> /Faq </main> + <Footer/> </div></MotionConfig></ThemeProvider>`
- [ ] Purane plain sections (MODULES, FeatureGrids, hard-coded pricing cards, FaqList, CtaBand) hatao — Faq section apna FinalCta khud laata hai.

### Task 4: Verify

**Files:**
- Test: existing `frontend/tests/proxy.test.ts`, `bun test` relevant suites

- [ ] Lint changed files: `bunx eslint` page.tsx, Pricing.tsx, HomeSpaBridge (ya `bun run lint` scope mein).
- [ ] Build: `bun run build` (frontend/) — expected PASS, `/` route static/SSR.
- [ ] SSR HTML check: build output/server se `/` fetch karke grep: "The HRMS software your whole company actually uses" (Hero H1), "Pricing that grows when you do", plan names, `<title>` canonical present.
- [ ] Existing tests chalao (proxy + marketing related) — expected PASS.
- [ ] Note manual check: production host par Book now -> demo -> Back flash-free hai ya nahi (browser mein user verify karega; localhost par purana /spa rasta dikhega kyunki proxy local ko /spa bhejta hai).

## Self-Review

- Spec coverage: pura visual (Task 3 sections), SEO retain (metadata untouched, SSR HTML Task 4), back-flash (Task 2 bridge + no lazy/Splash), Pricing live prices HTML mein (Task 1 prop + Task 4 grep). 
- Step scan: har step ek action; signatures Task 1/2 mein pinned.
- Type consistency: `initialPlans?: MarketingPlan[]` har jagah same; `HomeSpaBridge` naam consistent.
- Review Focus items: no-JS opacity (accepted, documented), bridge `/` guard (Task 2), session bootstrap (acceptable, documented), live price grep (Task 4), browser back manual (Task 4 note).
