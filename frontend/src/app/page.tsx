import type { Metadata } from "next";
import { headers } from "next/headers";
import AppRoot from "@/components/layout/AppRoot";
import { parseHostTopology } from "@/shared/tenant/host-topology";
import { SITE_URL } from "@/config/app";
import { MARKETING_FAQS } from "@/modules/marketing/ui/sections/faq-data";
import {
  FALLBACK_PLANS,
  normalizePlan,
  PLAN_ORDER,
  type MarketingPlan,
} from "@/modules/marketing/ui/sections/pricing-plan-data";
import {
  CtaBand,
  FaqList,
  FeatureGrid,
  LandingSection,
  LandingShell,
  PageWrap,
} from "@/modules/marketing/ui/landing/LandingSections";

const marketingMetadata: Metadata = {
  title: "WorkZen HR — HRMS Software in India | Payroll, Attendance & Leave",
  description:
    "Manage employee records, attendance, leave, Indian payroll, recruitment and performance in one HRMS. Start with WorkZen HR's free plan for up to 10 employees.",
  alternates: { canonical: "/" },
  openGraph: {
    title: "WorkZen HR — HRMS Software in India",
    description:
      "One HRMS for employee management, attendance, leave, payroll, recruitment and performance. Built for Indian teams.",
    url: SITE_URL,
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

export async function generateMetadata(): Promise<Metadata> {
  const requestHeaders = await headers();
  const host =
    requestHeaders.get("x-forwarded-host") ??
    requestHeaders.get("host") ??
    "";
  const topology = parseHostTopology(host, (process.env.NEXT_PUBLIC_BASE_DOMAIN ?? "workzenhr.in"));

  // Workspace and operator hosts are application surfaces, not public
  // marketing documents. Prevent a canonical marketing URL from leaking
  // onto tenant/platform workspaces.
  if (topology.surface !== "marketing") {
    return {
      title: "WorkZen HR Workspace",
      robots: { index: false, follow: false },
    };
  }

  return marketingMetadata;
}

const MODULES = [
  {
    title: "Employee management",
    desc: "Keep employee profiles, departments, designations, reporting lines, documents and employment history together in one structured directory.",
  },
  {
    title: "Attendance management",
    desc: "Manage shifts, web check-ins, attendance corrections and approval workflows. Connect supported biometric devices to bring attendance into the same system.",
  },
  {
    title: "Leave management",
    desc: "Configure leave types and policies, track balances and accruals, and manage employee requests through approval workflows.",
  },
  {
    title: "Payroll software for India",
    desc: "Manage salary structures, pay runs, approvals and payslips, with configurable PF, ESI, professional tax and TDS rule packs.",
  },
  {
    title: "Recruitment and onboarding",
    desc: "Organise job openings, candidates, interviews and hiring stages, then carry employee information into the HR workspace.",
  },
  {
    title: "Performance management",
    desc: "Run review cycles, track goals and maintain performance information alongside employee records.",
  },
  {
    title: "Employee self-service",
    desc: "Give employees a workspace to view relevant information, request leave and access available HR documents and payslips.",
  },
  {
    title: "Reports and workflows",
    desc: "Bring approvals, HR activity and workforce reporting together, with access scoped to each organisation.",
  },
];

const inr = (amount: number) =>
  `₹${amount.toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;

async function getPlans(): Promise<MarketingPlan[]> {
  const origin = (process.env.BACKEND_URL ?? "https://api.workzenhr.in").replace(/\\/+$/, "");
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
  // Keep the product SPA on tenant/platform/local hosts and for every
  // rewritten application path. Only the configured marketing host gets
  // this server-rendered public homepage.
  const requestHeaders = await headers();
  const host =
    requestHeaders.get("x-forwarded-host") ??
    requestHeaders.get("host") ??
    "";
  const topology = parseHostTopology(host, (process.env.NEXT_PUBLIC_BASE_DOMAIN ?? "workzenhr.in"));

  if (topology.surface !== "marketing") {
    return <AppRoot />;
  }

  const plans = await getPlans();

  return (
    <LandingShell>
      <PageWrap>
        <section className="relative overflow-hidden pb-14 pt-16 sm:pb-20 sm:pt-24">
          <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10">
            <div className="absolute left-1/2 top-[-220px] h-[440px] w-[840px] max-w-full -translate-x-1/2 rounded-full bg-emerald-200/30 blur-[110px] dark:bg-emerald-900/20" />
          </div>
          <div className="mx-auto max-w-3xl text-center">
            <span className="inline-flex items-center gap-2 rounded-full border border-emerald-200 bg-emerald-50 px-3 py-1 text-xs font-medium text-emerald-800 dark:border-emerald-900/60 dark:bg-emerald-950/60 dark:text-emerald-300">
              HR, payroll and people operations in one platform
            </span>
            <h1 className="mt-7 text-balance text-4xl font-semibold tracking-tight sm:text-5xl lg:text-[3.5rem] lg:leading-[1.05]">
              HRMS software for Indian companies that want simpler people operations.
            </h1>
            <p className="mx-auto mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
              WorkZen HR brings employee records, attendance, leave, payroll, recruitment and performance
              into one cloud-based HRMS — so your team can spend less time switching tools and more time
              supporting people.
            </p>
            <div className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <a
                href="/signup"
                className="inline-flex h-11 items-center justify-center gap-2 rounded-md bg-primary px-6 text-sm font-semibold text-primary-foreground transition-colors hover:bg-primary/90"
              >
                Start free
              </a>
              <a
                href="/demo"
                className="inline-flex h-11 items-center justify-center rounded-md border px-6 text-sm font-semibold transition-colors hover:bg-accent"
              >
                Book a demo
              </a>
            </div>
            <p className="mt-3 text-xs text-muted-foreground">
              Free Starter plan for up to 10 employees. See the <a className="underline underline-offset-4" href="/pricing">plans and pricing</a>.
            </p>
          </div>
        </section>

        <LandingSection
          id="features"
          title="The HRMS modules your team needs, connected"
          intro="Keep core people information in one place and connect everyday HR work across the employee lifecycle."
        >
          <FeatureGrid items={MODULES} />
        </LandingSection>

        <LandingSection
          id="india"
          title="HRMS and payroll workflows for India"
          intro="Manage everyday HR operations alongside payroll processes that account for Indian statutory components and organisation-specific policies."
        >
          <FeatureGrid
            items={[
              {
                title: "Indian payroll components",
                desc: "Configure payroll workflows for provident fund (PF), employee state insurance (ESI), professional tax and tax deducted at source (TDS). Review the payroll product details for supported calculations and exports.",
              },
              {
                title: "Attendance and leave together",
                desc: "Connect attendance records, shifts, leave balances and approvals with the employee information your HR team already maintains.",
              },
              {
                title: "Organisation workspaces",
                desc: "Give each organisation its own workspace, with role-based access and tenant-scoped employee information.",
              },
              {
                title: "Employee data portability",
                desc: "Use available import and export workflows to move employee and HR information without keeping every process in disconnected spreadsheets.",
              },
            ]}
          />
          <p className="mt-5 text-sm text-muted-foreground">
            Explore <a className="font-medium text-foreground underline underline-offset-4" href="/hrms-software">HRMS features</a> and <a className="font-medium text-foreground underline underline-offset-4" href="/payroll-software-india">Indian payroll capabilities</a>.
          </p>
        </LandingSection>

        <LandingSection
          id="how-it-works"
          title="A clearer way to manage the employee lifecycle"
          intro="Bring recurring people operations into one connected workflow."
        >
          <ol className="grid gap-4 md:grid-cols-3">
            {[
              {
                title: "Set up your organisation",
                desc: "Create your workspace and organise employee profiles, teams, roles and HR policies.",
              },
              {
                title: "Run everyday HR",
                desc: "Manage attendance, leave requests, approvals, recruitment and employee self-service.",
              },
              {
                title: "Manage payroll and performance",
                desc: "Use connected employee information for payroll workflows, payslips, reviews and reporting.",
              },
            ].map((step, index) => (
              <li key={step.title} className="rounded-xl border bg-card p-5">
                <span className="text-xs font-semibold uppercase tracking-wide text-primary">
                  Step {index + 1}
                </span>
                <h3 className="mt-3 font-semibold">{step.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-muted-foreground">{step.desc}</p>
              </li>
            ))}
          </ol>
        </LandingSection>

        <LandingSection
          id="pricing"
          title="Straightforward HRMS pricing"
          intro="Start with the free Starter plan and compare paid plans as your organisation's needs grow. Prices are shown in INR per employee per month, before applicable taxes."
        >
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {plans.map((plan) => {
              const monthly = plan.pricing.perSeatMonthlyPaise / 100;
              return (
                <article key={plan.key} className="flex flex-col rounded-xl border bg-card p-5">
                  {plan.isPopular ? (
                    <span className="mb-3 w-fit rounded-full bg-primary/10 px-2.5 py-1 text-xs font-semibold text-primary">
                      Popular
                    </span>
                  ) : null}
                  <h3 className="font-semibold">{plan.name}</h3>
                  <p className="mt-1 min-h-10 text-sm text-muted-foreground">{plan.description}</p>
                  <p className="mt-4">
                    <span className="text-2xl font-semibold">{monthly === 0 ? "Free" : inr(monthly)}</span>
                    {monthly > 0 ? <span className="text-xs text-muted-foreground"> / employee / month</span> : null}
                  </p>
                  <ul className="mt-4 flex-1 space-y-2 text-sm text-muted-foreground">
                    {plan.features.slice(0, 4).map((feature) => (
                      <li key={feature}>• {feature}</li>
                    ))}
                  </ul>
                  <a
                    href={monthly === 0 ? "/signup" : "/pricing"}
                    className="mt-5 inline-flex h-10 items-center justify-center rounded-md border px-4 text-sm font-semibold transition-colors hover:bg-accent"
                  >
                    {monthly === 0 ? "Start free" : "Compare plan"}
                  </a>
                </article>
              );
            })}
          </div>
          <p className="mt-4 text-xs text-muted-foreground">
            Pricing may vary by billing cycle and plan configuration. <a className="underline underline-offset-4" href="/pricing">View full pricing and plan details</a>.
          </p>
        </LandingSection>

        <LandingSection
          id="faq"
          title="Frequently asked questions about WorkZen HR"
          intro="Answers to common questions about the platform, HR workflows and getting started."
        >
          <FaqList faqs={MARKETING_FAQS} />
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand
            title="Bring your HR work into one place"
            text="Explore WorkZen HR's features, compare plans or book a walkthrough to see how the platform fits your organisation."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
