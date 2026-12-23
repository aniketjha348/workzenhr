import type { Metadata } from "next";
import { Check } from "lucide-react";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { MARKETING_FAQS } from "@/modules/marketing/ui/sections/faq-data";
import {
  FALLBACK_PLANS,
  normalizePlan,
  type MarketingPlan,
} from "@/modules/marketing/ui/sections/pricing-plan-data";
import {
  BreadcrumbJsonLd,
  CtaBand,
  FaqJsonLd,
  FaqList,
  LandingSection,
  LandingShell,
  PageWrap,
} from "@/modules/marketing/ui/landing/LandingSections";

export const metadata: Metadata = {
  // No per-plan amounts here: prices come from the live public catalog and
  // would silently contradict this metadata after any admin price change.
  title: "HRMS Pricing in India — Free Plan & Transparent Per-Employee Plans",
  description:
    "WorkZen HR pricing in India: a free Starter plan for up to 10 employees, plus per-employee Professional, Business and Enterprise plans. See live prices and what each HRMS plan includes.",
  alternates: { canonical: "/pricing" },
  openGraph: {
    title: "HRMS Pricing in India | WorkZen HR",
    description:
      "Free Starter plan for up to 10 employees, plus per-employee Professional, Business and Enterprise plans. Live INR pricing, exclusive of taxes.",
    url: `${SITE_URL}/pricing`,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

const inr = (n: number) => `₹${n.toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;
const PLAN_SORT_ORDER = ["starter", "professional", "business", "enterprise"];
function sortPlans(plans: MarketingPlan[]): MarketingPlan[] {
  return [...plans].sort((a, b) => {
    const ai = PLAN_SORT_ORDER.indexOf(a.key);
    const bi = PLAN_SORT_ORDER.indexOf(b.key);
    return (ai === -1 ? 99 : ai) - (bi === -1 ? 99 : bi);
  });
}

/**
 * Live pricing from the platform-admin-managed catalog
 * (GET /api/v1/public/plans), so price edits in the platform console
 * reflect here without a redeploy. Falls back to the static catalog if
 * the API is unreachable.
 */
async function getLivePlans(): Promise<MarketingPlan[]> {
  const origin = (process.env.BACKEND_URL ?? "https://api.workzenhr.in").replace(/\/+$/, "");
  try {
    const res = await fetch(`${origin}/api/v1/public/plans`, {
      next: { revalidate: 300 },
      // Bound the server fetch: a hung backend must not block ISR for minutes.
      signal: AbortSignal.timeout(5_000),
    });
    if (!res.ok) return FALLBACK_PLANS;
    const body = (await res.json()) as { data?: { rows?: unknown[] } };
    const rows = Array.isArray(body?.data?.rows) ? body.data.rows : [];
    const plans = rows
      .map((row) => normalizePlan(row))
      .filter((plan): plan is MarketingPlan => plan !== null);
    return plans.length > 0 ? sortPlans(plans) : FALLBACK_PLANS;
  } catch {
    return FALLBACK_PLANS;
  }
}

export default async function PricingPage() {
  const plans = await getLivePlans();
  const faqs = MARKETING_FAQS.filter((f) => [4, 3].includes(MARKETING_FAQS.indexOf(f)));
  return (
    <LandingShell>
      <PageWrap>
        <BreadcrumbJsonLd
          trail={[
            { name: "Home", path: "/" },
            { name: "Pricing", path: "/pricing" },
          ]}
        />
        <div className="pb-4 pt-12 sm:pt-16">
          <h1 className="max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            HRMS pricing for Indian companies
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            Start free with up to 10 employees. Paid plans are billed per employee per month in INR,
            exclusive of taxes — upgrade whenever you need payroll, recruitment or advanced modules.
            Nothing is ever deleted without notice.
          </p>
        </div>

        <LandingSection id="plans" title="Plans compared">
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
            {plans.map((plan) => {
              const monthlyInr = plan.pricing.perSeatMonthlyPaise / 100;
              const yearlyInr = plan.pricing.perSeatYearlyPaise / 100;
              const isEnterprise = plan.key === "enterprise";
              const ctaHref = monthlyInr === 0 ? "/signup" : isEnterprise ? "/demo" : `/signup?plan=${encodeURIComponent(plan.key)}`;
              const ctaLabel = monthlyInr === 0 ? "Start free" : isEnterprise ? "Book a demo" : `Choose ${plan.name}`;
              return (
                <article
                  key={plan.key}
                  className="relative flex flex-col rounded-lg border bg-card p-6 shadow-xs"
                >
                  {plan.isPopular ? (
                    <span className="absolute -top-3 left-6 rounded-full bg-primary px-2.5 py-0.5 text-xs font-semibold text-primary-foreground">
                      Most popular
                    </span>
                  ) : null}
                  <h3 className="text-lg font-semibold">{plan.name}</h3>
                  <p className="mt-1 text-sm text-muted-foreground">{plan.description}</p>
                  <p className="mt-4">
                    <span className="text-3xl font-semibold tracking-tight">
                      {monthlyInr === 0 ? "Free" : inr(monthlyInr)}
                    </span>
                    {monthlyInr > 0 ? (
                      <span className="text-sm text-muted-foreground"> / employee / month</span>
                    ) : null}
                  </p>
                  <p className="mt-1 text-xs text-muted-foreground">
                    {monthlyInr === 0
                      ? `Free forever · Up to ${plan.maxEmployees} employees`
                      : `${inr(yearlyInr)} / employee / year`}
                  </p>
                  <ul className="mt-5 flex-1 space-y-2 text-sm text-muted-foreground">
                    {plan.features.map((feature) => (
                      <li key={feature} className="flex items-start gap-2">
                        <Check className="mt-0.5 h-4 w-4 shrink-0 text-primary-strong" aria-hidden="true" />
                        <span>{feature}</span>
                      </li>
                    ))}
                  </ul>
                  <a
                    href={ctaHref}
                    className={
                      plan.isPopular || monthlyInr === 0
                        ? "mt-6 inline-flex h-10 items-center justify-center rounded-md bg-primary px-4 text-sm font-semibold text-primary-foreground transition-colors hover:bg-primary/90"
                        : "mt-6 inline-flex h-10 items-center justify-center rounded-md border border-input bg-background px-4 text-sm font-semibold text-foreground transition-colors hover:bg-muted"
                    }
                  >
                    {ctaLabel}
                  </a>
                </article>
              );
            })}
          </div>
          <p className="mt-4 text-xs text-muted-foreground">
            Prices are exclusive of taxes. Enterprise includes custom domains, dedicated success management and
            advanced controls — talk to us for volumes above the listed caps.
          </p>
        </LandingSection>

        <FaqJsonLd faqs={faqs} />
        <LandingSection id="faq" title="Pricing questions">
          <FaqList faqs={faqs} />
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand
            title="Start free, upgrade when you grow"
            text="The Starter plan is free forever for up to 10 employees. Add payroll and advanced modules whenever your team needs them."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
