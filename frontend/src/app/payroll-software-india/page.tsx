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
  StepsList,
} from "@/modules/marketing/ui/landing/LandingSections";

export const metadata: Metadata = {
  title: "Payroll Software in India — PF, ESI, PT & TDS Payroll",
  description:
    "Online payroll software in India with PF, ESI, professional tax and TDS as versioned statutory rule packs: pay runs, maker-checker approval, payslips, loans, contractors, ECR/ESI/PT exports and Form 16 support.",
  alternates: { canonical: "/payroll-software-india" },
  openGraph: {
    title: "Payroll Software in India | WorkZen HR",
    description:
      "Payroll with PF, ESI, PT and TDS as configurable, versioned rule packs — pay runs, approvals, payslips, loans, contractors and statutory exports in one workspace.",
    url: `${SITE_URL}/payroll-software-india`,
    images: [SOCIAL_IMAGE],
    siteName: "WorkZen HR",
    locale: "en_IN",
    type: "website",
  },
};

const STATUTORY = [
  {
    title: "Provident Fund (PF)",
    desc: "Employee and employer shares on capped wages with EPS diversion and EDLI — ceilings and rates come from the active rule pack for the pay period.",
  },
  {
    title: "ESI",
    desc: "Contribution rates and the wage threshold are rule-pack driven; the engine tests eligibility on the floored wage and rounds each share per statute.",
  },
  {
    title: "Professional tax & LWF",
    desc: "State professional-tax slabs (including February special amounts and annual caps against year-to-date) plus labour-welfare-fund configuration per tenant.",
  },
  {
    title: "TDS on salary",
    desc: "FY-wise slabs, standard deduction, rebate and marginal relief, Chapter VI-A deductions and tax proofs — projected per employee against the chosen regime.",
  },
  {
    title: "Gratuity & statutory bonus",
    desc: "Gratuity provision accrual and statutory-bonus accrual are computed with the run and visible on the payslip breakup.",
  },
  {
    title: "Wages definition (50% rule)",
    desc: "The wages-code floor is applied as configurable rule-pack logic, so basic-pay restructuring flows through PF/ESI/PT consistently.",
  },
];

const MONTH_STEPS = [
  {
    title: "Configure templates and structures",
    desc: "Salary templates define components (fixed, percentage of Basic/Gross/CTC, balance-of-CTC, formula lines); each employee gets an effective-dated salary structure revision.",
  },
  {
    title: "Run payroll",
    desc: "Create a regular, off-cycle, bonus or final-settlement run for the period and pay group. Attendance LOP, arrears, loans and contractor payslips fold into the same compute pass.",
  },
  {
    title: "Validate, then approve (maker-checker)",
    desc: "Review totals and the validation panel, submit for approval — the preparer cannot approve their own run. Statutory rule acknowledgment can gate approval when enabled.",
  },
  {
    title: "Record payment and lock",
    desc: "Record bank payments per employee, mark the run paid (journal generated automatically), then lock it. Reversal is blocked once locked.",
  },
  {
    title: "Disburse and file",
    desc: "Export bank advice (NEFT), PF ECR, ESI and PT files; record TDS challans; download 24Q and employee tax certificates.",
  },
];

export default function PayrollSoftwareIndiaPage() {
  const faqs = MARKETING_FAQS.filter((f) =>
    [2, 4, 3].includes(MARKETING_FAQS.indexOf(f)),
  );
  return (
    <LandingShell>
      <PageWrap>
        <BreadcrumbJsonLd
          trail={[
            { name: "Home", path: "/" },
            { name: "Payroll software in India", path: "/payroll-software-india" },
          ]}
        />
        <div className="pb-4 pt-12 sm:pt-16">
          <h1 className="max-w-3xl text-balance text-4xl font-semibold tracking-tight sm:text-5xl">
            Payroll software in India, built on versioned rule packs
          </h1>
          <p className="mt-5 max-w-2xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
            WorkZen HR computes Indian payroll — PF, ESI, professional tax, TDS, gratuity and bonus — from
            versioned statutory rule packs instead of hard-coded formulas, so every payslip can be traced to
            the exact rules that produced it.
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
              See payroll pricing
            </a>
          </div>
        </div>

        <LandingSection
          id="statutory"
          title="Statutory components, as versioned rule packs"
          intro="Rates, ceilings and slabs live in published rule versions keyed to the financial year — change them once, apply them consistently, and keep an audit trail of what ran."
        >
          <FeatureGrid items={STATUTORY} />
        </LandingSection>

        <LandingSection id="monthly-run" title="How a payroll month runs">
          <StepsList steps={MONTH_STEPS} />
        </LandingSection>

        <LandingSection
          id="exports"
          title="Exports your CA, bank and PF office actually use"
        >
          <FeatureGrid
            items={[
              {
                title: "PF ECR / ESI / PT files",
                desc: "Generated from the paid run with the same rounding the engine applied — no spreadsheet rework.",
              },
              {
                title: "Bank advice (NEFT)",
                desc: "Net-pay file per run, gated to approvers, after payment recording.",
              },
              {
                title: "TDS challans, returns & 24Q",
                desc: "Record challans against the run total, download annexure CSV and the 24Q text file.",
              },
              {
                title: "Contractor TDS & 26Q",
                desc: "Contractor payslips with TDS under the Income-tax Act §393 rates (2% technical / 10% professional presentation), portal access for contractors, and 26Q export.",
              },
              {
                title: "Loans, advances & arrears",
                desc: "Reducing-balance loan schedules recovered due-order inside the run, with arrears from mid-period revisions folded into the next computation.",
              },
              {
                title: "GL journal",
                desc: "A balanced journal is generated on mark-paid and can be exported or synced as a payload to your accounting system.",
              },
            ]}
          />
        </LandingSection>

        <FaqJsonLd faqs={faqs} />
        <LandingSection id="faq" title="Payroll questions, answered">
          <FaqList faqs={faqs} />
        </LandingSection>

        <div className="pb-16 pt-4">
          <CtaBand
            title="Run this month's payroll in WorkZen"
            text="Start free with the Starter plan, or book a demo and we will walk through a full PF-to-payslip run with your own salary structure."
          />
        </div>
      </PageWrap>
    </LandingShell>
  );
}
