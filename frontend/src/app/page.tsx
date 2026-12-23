import type { Metadata } from "next";
import { MotionConfig } from "framer-motion";
import { ThemeProvider } from "next-themes";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { MARKETING_FAQS } from "@/modules/marketing/ui/sections/faq-data";
import { FaqJsonLd } from "@/modules/marketing/ui/landing/LandingSections";
import {
  FALLBACK_PLANS,
  normalizePlan,
  PLAN_ORDER,
  type MarketingPlan,
} from "@/modules/marketing/ui/sections/pricing-plan-data";
import { Navbar } from "@/modules/marketing/ui/sections/Navbar";
import { Hero } from "@/modules/marketing/ui/sections/Hero";
import { Features } from "@/modules/marketing/ui/sections/Features";
import { DashboardPreview } from "@/modules/marketing/ui/sections/DashboardPreview";
import { Industries } from "@/modules/marketing/ui/sections/Industries";
import { CompareStrip } from "@/modules/marketing/ui/sections/CompareStrip";
import { Pricing } from "@/modules/marketing/ui/sections/Pricing";
import { Faq } from "@/modules/marketing/ui/sections/Faq";
import { Footer } from "@/modules/marketing/ui/sections/Footer";
import { HomeSpaBridge } from "@/modules/marketing/ui/landing/HomeSpaBridge.client";

// Server-rendered homepage: the original marketing sections render into the
// initial HTML (headings, copy and live plan prices included), so crawlers
// and AI answer engines that never run JavaScript still get the full page.
// Interactivity and animation hydrate client-side; section navigation goes
// through the legacy SPA navigate() helper, which HomeSpaBridge completes
// via the Next router on this page.
export const metadata: Metadata = {
  title: "WorkZen HR — HRMS Software in India | Payroll, Attendance & Leave",
  description:
    "Manage employee records, attendance, leave, Indian payroll, recruitment and performance in one cloud-based HRMS for Indian teams.",
  alternates: { canonical: "/" },
  openGraph: {
    title: "WorkZen HR — HRMS Software in India",
    description:
      "One HRMS for employee management, attendance, leave, payroll, recruitment and performance. Built for Indian teams.",
    url: SITE_URL,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

async function getPlans(): Promise<MarketingPlan[]> {
  const origin = (process.env.BACKEND_URL ?? "https://api.workzenhr.in").replace(/\/+$/, "");
  try {
    const response = await fetch(`${origin}/api/v1/public/plans`, {
      next: { revalidate: 300 },
      signal: AbortSignal.timeout(5_000),
    });
    if (!response.ok) return [...FALLBACK_PLANS];
    const body = (await response.json()) as { data?: { rows?: unknown[] } };
    const rows = Array.isArray(body?.data?.rows) ? body.data.rows : [];
    const live = rows
      .map(normalizePlan)
      .filter((plan): plan is MarketingPlan => plan !== null);
    const source = live.length > 0 ? live : [...FALLBACK_PLANS];
    return source.sort(
      (a, b) => (PLAN_ORDER[a.key] ?? a.priceMonthly) - (PLAN_ORDER[b.key] ?? b.priceMonthly),
    );
  } catch {
    return [...FALLBACK_PLANS];
  }
}

export default async function Home() {
  const plans = await getPlans();

  return (
    <ThemeProvider attribute="class" defaultTheme="light" enableSystem disableTransitionOnChange>
      <MotionConfig reducedMotion="user">
        <FaqJsonLd faqs={MARKETING_FAQS} />
        <HomeSpaBridge />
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
            <Features />
            <DashboardPreview />
            <Industries />
            <CompareStrip />
            <Pricing initialPlans={plans} />
            <Faq />
          </main>

          <Footer />
        </div>
      </MotionConfig>
    </ThemeProvider>
  );
}
