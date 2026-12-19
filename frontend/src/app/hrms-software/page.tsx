import type { Metadata } from "next";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { MARKETING_FAQS } from "@/modules/marketing/ui/sections/faq-data";
import {
  BreadcrumbJsonLd,
  CtaBand,
  FaqJsonLd,
  FaqList,
  FeatureGrid,
  LandingSection,
  LandingShell,
  PageWrap,
} from "@/modules/marketing/ui/landing/LandingSections";

export const metadata: Metadata = {
  title: "HRMS Software in India — Features, Pricing & Payroll",
  description:
    "WorkZen HR is HRMS software in India: employee records, attendance with biometric sync, leave, payroll with PF/ESI/PT/TDS, recruitment and performance. Free plan for up to 10 employees — see features and per-employee pricing.",
  alternates: { canonical: "/hrms-software" },
  openGraph: {
    title: "HRMS Software in India | WorkZen HR",
    description:
      "Cloud HRMS software in India — attendance, leave, payroll with PF/ESI/PT/TDS, recruitment and performance in one secure, tenant-isolated workspace.",
    url: `${SITE_URL}/hrms-software`,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

const MODULES = [
  {
    title: "Employee management",
    desc: "Directory, org chart, departments, teams, locations, designations and grades — with profile sections, custom fields and CSV import/export.",
  },
  {
    title: "Attendance management",
    desc: "Web punch in/out, shifts and assignments, corrections with multi-level approval chains, holidays, and biometric ingestion from ZKTeco/eSSL, Matrix and Hikvision devices.",
  },
  {
    title: "Leave management",
    desc: "Leave types and policies, accruals, carry-forward, balances, team calendar, blackouts and a maker-aware apply/approve flow.",
  },
  {
    title: "Payroll software (India)",
    desc: "Salary templates and structures, pay runs with maker-checker approval, payslips, loans, contractors — with PF, ESI, professional tax and TDS as versioned statutory rule packs.",
  },
  {
    title: "Recruitment",
    desc: "Job openings, candidate pipeline, interviews, analytics and public careers pages with online applications.",
  },
  {
    title: "Performance",
    desc: "Review cycles, goals and ratings linked to the same employee record your HR team already maintains.",
  },
  {
    title: "Documents",
    desc: "Tenant-prefixed private storage, visibility-scoped downloads and a full access log for every file.",
  },
  {
    title: "Approvals & workflows",
    desc: "Configurable multi-level approval chains for leave, expenses and attendance corrections, with an actionable inbox.",
  },
  {
    title: "Reports & dashboards",
    desc: "Headcount, attendance, leave and payroll reporting for leadership — computed from live tenant data, scoped per workspace.",
  },
];

export default function HrmsSoftwarePage() {
  return (
    <LandingShell>
      <PageWrap>
        <BreadcrumbJsonLd
          trail={[
            { name: "Home", path: "/" },
            { name: "HRMS software in India", path: "/hrms-software" },
          ]}
        />
        <div className="pb-4 pt-12 sm:pt-16">
          <h1 className="max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            HRMS software in India for growing companies
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            WorkZen HR replaces spreadsheets and scattered HR tools with one cloud HRMS: employee records,
            attendance, leave, payroll, recruitment and performance — every organization in its own isolated
            workspace, live at its own subdomain within seconds of signing up.
          </p>
          <div className="mt-8 flex flex-wrap gap-3">
            <a
              href="/signup"
              className="inline-flex h-11 items-center rounded-md bg-primary px-5 text-sm font-semibold text-primary-foreground transition-colors hover:bg-primary/90"
            >
              Start free
            </a>
            <a
              href="/pricing"
              className="inline-flex h-11 items-center rounded-md border px-5 text-sm font-semibold transition-colors hover:bg-accent"
            >
              See HRMS pricing
            </a>
          </div>
        </div>

        <LandingSection
          id="features"
          title="Every HRMS module, in one workspace"
          intro="No stitching together point tools. The same employee record flows through attendance, leave, payroll and performance."
        >
          <FeatureGrid items={MODULES} />
        </LandingSection>

        <LandingSection
          id="india"
          title="Built for Indian payroll and compliance"
          intro="Indian statutory payroll is not an afterthought bolted onto a global template — PF, ESI, professional tax and TDS are modelled as configurable, versioned rule sets."
        >
          <FeatureGrid
            items={[
              {
                title: "Versioned statutory rules",
                desc: "Rate and ceiling changes are reviewed against official notifications, versioned, and only then reach production — every payslip traces to the exact rule set that produced it.",
              },
              {
                title: "Statutory exports",
                desc: "PF ECR, ESI and professional-tax files, bank-advice (NEFT) files, TDS challans and returns, and Form 16 support from the same paid run.",
              },
              {
                title: "Tenant isolation at the database",
                desc: "Each company is a separate tenant. PostgreSQL row-level security scopes every record to its workspace; one company's admins can never query another's data.",
              },
              {
                title: "Your data stays yours",
                desc: "Export employees, attendance, leave and payroll to CSV at any time. Import from spreadsheets or another HRMS with a validated mapping wizard.",
              },
            ]}
          />
        </LandingSection>

        <LandingSection
          id="pricing-teaser"
          title="HRMS pricing in India"
          intro="Per-employee pricing in INR, exclusive of taxes. Start free — upgrade when you outgrow the Starter plan."
        >
          <ul className="grid gap-3 text-sm sm:grid-cols-2 lg:grid-cols-4">
            {[
              ["Starter", "₹0"],
              ["Professional", "₹149"],
              ["Business", "₹249"],
              ["Enterprise", "₹499"],
            ].map(([name, price]) => (
              <li key={name} className="rounded-lg border bg-card p-4 shadow-xs">
                <span className="font-semibold">{name}</span>{" "}
                <span className="text-muted-foreground">
                  — {price} / employee / month
                </span>
              </li>
            ))}
          </ul>
          <p className="mt-4 text-sm">
            <a href="/pricing" className="font-medium text-emerald-700 underline-offset-4 hover:underline dark:text-emerald-400">
              Compare plans and features
            </a>
          </p>
        </LandingSection>

        <FaqJsonLd faqs={MARKETING_FAQS} />
        <LandingSection id="faq" title="HRMS software — frequently asked questions">
          <FaqList faqs={MARKETING_FAQS} />
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand
            title="Run HR on one system of record"
            text="Start with the free Starter plan for up to 10 employees, or book a walkthrough and we will map WorkZen to your current HR process."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
