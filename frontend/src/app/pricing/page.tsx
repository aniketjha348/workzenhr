import type { Metadata } from "next";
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
  title: "HRMS Pricing in India — Free Plan & Paid Plans from ₹149",
  description:
    "WorkZen HR pricing in India: Starter free forever (up to 10 employees), Professional ₹149, Business ₹249 and Enterprise ₹499 per employee per month. See what each HRMS plan includes.",
  alternates: { canonical: "/pricing" },
  openGraph: {
    title: "HRMS Pricing in India | WorkZen HR",
    description:
      "Free Starter plan for up to 10 employees; Professional ₹149, Business ₹249, Enterprise ₹499 per employee per month (INR, excl. taxes).",
    url: `${SITE_URL}/pricing`,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

const inr = (n: number) => `₹${n.toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;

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
    return plans.length > 0 ? plans : FALLBACK_PLANS;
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
                      ? "Free forever · No credit card required"
                      : `${inr(yearlyInr)} / employee / year`}
                  </p>
                  <ul className="mt-5 flex-1 space-y-2 text-sm text-muted-foreground">
                    {plan.features.map((feature) => (
                      <li key={feature}>{feature}</li>
                    ))}
                  </ul>
                  <a
                    href={monthlyInr === 0 ? "/signup" : "/demo"}
                    className="mt-6 inline-flex h-10 items-center justify-center rounded-md bg-primary px-4 text-sm font-semibold text-primary-foreground transition-colors hover:bg-primary/90"
                  >
                    {monthlyInr === 0 ? "Start free" : "Book a demo"}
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
