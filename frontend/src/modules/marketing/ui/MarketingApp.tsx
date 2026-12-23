"use client";

// WorkZen HR — marketing site (#/) composed of standalone section modules.
// Handles two surfaces: the marketing home and the #/demo sub-page. Hash
// paths that match a home section id (#/pricing, #/features, ...) render the
// home and scroll to that section anchor.
// Below-the-fold sections (and the demo/careers sub-pages) are React.lazy
// boundaries: the anonymous first paint only pays for Navbar + Hero, and
// framer-motion/reveal code for lower sections streams in behind stable
// placeholders.
import { lazy, Suspense, useEffect } from "react";
import { MotionConfig } from "framer-motion";
import { consumePendingScroll, type RouteInfo } from "@/components/layout/router.client";
// From the leaf loader module, not lazy-pages: lazy-pages is what dynamically
// imports this module, so importing it back was a cycle.
import { loadMarketingCareers, loadMarketingDemo } from "@/components/layout/marketing-subpages";
import { isMarketingAnchor } from "@/shared/constants/spa-routes";
import { NotFoundPage } from "@/components/shared/ErrorPages";
import { preferredScrollBehavior } from "@/shared/utils/scroll";

import { Navbar } from "./sections/Navbar";
import { Hero } from "./sections/Hero";
import { ProductFacts } from "./sections/ProductFacts";

// Demo/careers are real navigations (footer <Link> targets), so their
// loaders live in the shared lazy-pages registry: <Link> hover/focus
// intent preloads the exact memoized chunk these boundaries suspend on.
// The below-fold sections stay local lazies — they mount (and therefore
// load) with the home page itself, leaving nothing to intent-preload.
const DemoRequestPage = lazy(loadMarketingDemo);
const CareersPage = lazy(loadMarketingCareers);
const LegalPage = lazy(() => import("./LegalPage").then((m) => ({ default: m.LegalPage })));
const Features = lazy(() =>
  import("./sections/Features").then((m) => ({ default: m.Features })),
);
const StatsBand = lazy(() =>
  import("./sections/StatsBand").then((m) => ({ default: m.StatsBand })),
);
const DashboardPreview = lazy(() =>
  import("./sections/DashboardPreview").then((m) => ({ default: m.DashboardPreview })),
);
const Industries = lazy(() =>
  import("./sections/Industries").then((m) => ({ default: m.Industries })),
);
const CompareStrip = lazy(() =>
  import("./sections/CompareStrip").then((m) => ({ default: m.CompareStrip })),
);
const Pricing = lazy(() =>
  import("./sections/Pricing").then((m) => ({ default: m.Pricing })),
);
const Faq = lazy(() => import("./sections/Faq").then((m) => ({ default: m.Faq })));
const Footer = lazy(() => import("./sections/Footer").then((m) => ({ default: m.Footer })));

function SectionFallback({ className = "h-80" }: { className?: string }) {
  return <div className={`${className} w-full animate-pulse bg-muted/30`} aria-hidden />;
}

export default function MarketingApp({ route }: { route: RouteInfo }) {
  useEffect(() => {
    const id = consumePendingScroll();
    if (!id) return;
    requestAnimationFrame(() => document.getElementById(id)?.scrollIntoView({ behavior: preferredScrollBehavior() }));
  }, [route]);

  if (route.segments[0] === "demo") {
    return (
      <MotionConfig reducedMotion="user">
        <Suspense fallback={<SectionFallback className="min-h-screen" />}>
          <DemoRequestPage />
        </Suspense>
      </MotionConfig>
    );
  }

  if (route.segments[0] === "careers") {
    return (
      <MotionConfig reducedMotion="user">
        <Suspense fallback={<SectionFallback className="min-h-screen" />}>
          <CareersPage route={route} />
        </Suspense>
      </MotionConfig>
    );
  }

  // Legal & trust surfaces: /privacy, /terms, /security, /dpa (footer links).
  const legalDoc = route.segments[0];
  if (legalDoc === "privacy" || legalDoc === "terms" || legalDoc === "security" || legalDoc === "dpa") {
    return (
      <MotionConfig reducedMotion="user">
        <Suspense fallback={<SectionFallback className="min-h-screen" />}>
          <LegalPage doc={legalDoc} />
        </Suspense>
      </MotionConfig>
    );
  }

  // "/pricing", "/features", … → render home, then scroll to the anchor.
  const anchor =
    route.path === "/" ? null : route.path.replace(/^\//, "").split("/")[0] || null;

  // Client-side soft-404 gate (server half is the spa-routes allowlist in
  // next.config.ts): paths that pass the server union but are not mounted
  // marketing anchors (e.g. /employees typed on the apex host, /industries)
  // render the branded 404 view instead of a home page with a dead scroll.
  if (anchor !== null && !isMarketingAnchor(anchor)) {
    return <NotFoundPage />;
  }

  return (
    <MotionConfig reducedMotion="user">
      <MarketingHome anchor={anchor} />
    </MotionConfig>
  );
}

function MarketingHome({ anchor }: { anchor: string | null }) {
  useEffect(() => {
    if (!anchor) return;
    // Below-fold sections are lazy: the anchor target may not be mounted
    // on the first tick — retry briefly until it appears.
    let cancelled = false;
    let tries = 0;
    const tryScroll = () => {
      if (cancelled) return;
      const el = document.getElementById(anchor);
      if (el) {
        el.scrollIntoView({ behavior: preferredScrollBehavior(), block: "start" });
        return;
      }
      if (++tries < 20) window.setTimeout(tryScroll, 150);
    };
    const timer = window.setTimeout(tryScroll, 120);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [anchor]);

  return (
    <div className="flex min-h-screen flex-col bg-background text-foreground">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-(--layer-system) focus:rounded-md focus:bg-background focus:px-4 focus:py-2 focus:text-sm focus:font-medium focus:shadow-md"
      >
        Skip to content
      </a>

      <Navbar />

      <main id="main-content" className="flex-1">
        <Hero />
        <ProductFacts />
        <Suspense fallback={<SectionFallback />}>
          <Features />
        </Suspense>
        <Suspense fallback={<SectionFallback className="h-48" />}>
          <StatsBand />
        </Suspense>
        <Suspense fallback={<SectionFallback />}>
          <DashboardPreview />
        </Suspense>
        <Suspense fallback={<SectionFallback />}>
          <Industries />
        </Suspense>
        <Suspense fallback={<SectionFallback className="h-64" />}>
          <CompareStrip />
        </Suspense>
        <Suspense fallback={<SectionFallback />}>
          <Pricing />
        </Suspense>
        <Suspense fallback={<SectionFallback />}>
          <Faq />
        </Suspense>
      </main>

      <Suspense fallback={<SectionFallback className="h-64" />}>
        <Footer />
      </Suspense>
    </div>
  );
}
