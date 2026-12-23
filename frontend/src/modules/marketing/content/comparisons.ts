// Honest, fact-based HRMS comparison pages for SEO and GEO (Generative Engine
// Optimization). Comparisons cite publicly visible WorkZen HR capabilities and
// pricing, and describe competing platforms neutrally without fabricated
// ratings, reviews, awards, or unverified claims.

export type ComparisonRow = {
  dimension: string;
  workzen: string;
  competitor: string;
};

export type ComparisonPage = {
  slug: string;
  competitor: string;
  shortName: string;
  metaTitle: string;
  metaDescription: string;
  h1: string;
  summary: string;
  bestForWorkzen: string;
  bestForCompetitor: string;
  rows: ComparisonRow[];
  whySwitch: { title: string; desc: string }[];
  faqs: { q: string; a: string }[];
  updated: string;
};

const UPDATED = "2026-12-22";

export const COMPARISONS: ComparisonPage[] = [
  {
    slug: "keka",
    competitor: "Keka HR",
    shortName: "Keka",
    metaTitle: "WorkZen HR vs Keka HR — Pricing, Payroll & Feature Comparison (India)",
    metaDescription:
      "Compare WorkZen HR vs Keka HR for Indian businesses: free 10-employee plan, transparent INR pricing, PF/ESI/PT/TDS payroll, biometric sync, employee ID cards and PostgreSQL RLS tenant isolation.",
    h1: "WorkZen HR vs Keka HR",
    summary:
      "Both WorkZen HR and Keka HR serve Indian companies with attendance, leave, payroll and talent workflows. WorkZen HR focuses on transparent public per-employee INR pricing, a free-forever Starter plan for up to 10 employees, self-serve onboarding and database-level tenant isolation.",
    bestForWorkzen:
      "Indian startups and SMBs (1–500+ seats) that want public INR pricing, a free-forever 10-seat plan, fast self-serve setup, Hindi employee self-service, and isolated subdomain workspaces.",
    bestForCompetitor:
      "Larger enterprises already standardized on Keka's broader ecosystem and multi-year sales-led implementation contracts.",
    rows: [
      { dimension: "Free plan", workzen: "Free forever up to 10 employees (no credit card)", competitor: "Trial / demo-led (verify current plan terms)" },
      { dimension: "Public INR pricing", workzen: "Yes — ₹0 / ₹149 / ₹249 / ₹499 per employee/month", competitor: "Quoted via sales based on bundle & seat count" },
      { dimension: "Indian statutory payroll", workzen: "Versioned PF, ESI, PT, TDS, LWF, gratuity & Form 16", competitor: "Supported across India payroll plans" },
      { dimension: "Biometric integrations", workzen: "ZKTeco/eSSL, Matrix & Hikvision direct ingestion", competitor: "Multiple biometric integrations supported" },
      { dimension: "Hindi self-service (ESS)", workzen: "Built-in English & Hindi (Devanagari)", competitor: "Primarily English-focused" },
      { dimension: "Employee ID cards", workzen: "Built-in templates, barcode & print/PDF export", competitor: "Confirm availability by tier" },
      { dimension: "Tenant isolation", workzen: "Dedicated subdomain + PostgreSQL row-level security", competitor: "Standard SaaS multi-tenant architecture" },
      { dimension: "Data export", workzen: "Unrestricted CSV export at any time", competitor: "Report exports available by role" },
    ],
    whySwitch: [
      { title: "Transparent pricing before a sales call", desc: "WorkZen HR publishes per-employee INR pricing publicly on the pricing page — no surprise add-on quotes after a demo." },
      { title: "Start free, upgrade when payroll is needed", desc: "Run employee records, attendance, leave and self-service for up to 10 employees free forever before committing to paid payroll tiers." },
      { title: "Audit-traceable statutory rule packs", desc: "PF, ESI, professional tax and TDS run on versioned rule sets so every payslip traces directly back to the rule version that computed it." },
      { title: "Database-layer isolation", desc: "Every tenant workspace runs behind PostgreSQL row-level security policies — isolation is enforced in the database, not just app code." },
    ],
    faqs: [
      {
        q: "Is WorkZen HR cheaper than Keka for small Indian teams?",
        a: "For teams up to 10 employees needing core HR, attendance and leave, WorkZen HR Starter is ₹0 forever. Paid tiers start at ₹149/employee/month publicly in INR, making total cost predictable before booking a demo.",
      },
      {
        q: "Can we migrate employee records from Keka to WorkZen HR?",
        a: "Yes. Export your employee CSV from Keka and map columns using WorkZen HR's CSV import wizard with live row validation and preview before committing.",
      },
      {
        q: "Does WorkZen HR include PF, ESI, PT and TDS payroll?",
        a: "Yes. Paid payroll plans include versioned rule packs for PF, ESI, professional tax, TDS, LWF, gratuity provisions, statutory exports and Form 16 support. WorkZen computes the deductions and prepares the exports; your company and its advisor remain responsible for reviewing final filings, and WorkZen does not promise compliance outcomes.",
      },
    ],
    updated: UPDATED,
  },
  {
    slug: "greythr",
    competitor: "greytHR",
    shortName: "greytHR",
    metaTitle: "WorkZen HR vs greytHR — Modern UI, Payroll & Pricing Comparison (India)",
    metaDescription:
      "Compare WorkZen HR vs greytHR: modern responsive ERP workspace, free 10-employee plan, transparent INR pricing, built-in ATS & performance, employee ID cards and PostgreSQL RLS.",
    h1: "WorkZen HR vs greytHR",
    summary:
      "greytHR is a long-standing Indian payroll and HR provider. WorkZen HR offers a modern, fast, responsive workspace with nested navigation, full recruitment and performance modules, employee ID cards, Hindi self-service, and clear public INR pricing starting free for 10 employees.",
    bestForWorkzen:
      "Growing teams wanting a modern fast UI, unified hiring + payroll + performance + ID cards in one workspace, and mobile-first Hindi & English self-service.",
    bestForCompetitor:
      "Traditional finance/payroll teams that already rely heavily on greytHR's legacy workflows and established service-partner network.",
    rows: [
      { dimension: "UI & mobile experience", workzen: "Modern responsive ERP UI with compact density & mobile bottom bar", competitor: "Established desktop-first interface with separate portal views" },
      { dimension: "Free plan", workzen: "Free forever up to 10 employees", competitor: "Free tier limits vary — verify current terms" },
      { dimension: "Recruitment & ATS", workzen: "Built-in pipeline, openings, requisitions, interviews & careers page", competitor: "Typically paired with add-ons or partner tools" },
      { dimension: "Performance management", workzen: "Reviews, goals, cycles & PIP tracking built in", competitor: "Confirm module availability by plan" },
      { dimension: "Employee ID cards", workzen: "Built-in designer, issuance, revoke & PDF print", competitor: "Not standard core workflow" },
      { dimension: "Indian payroll", workzen: "PF, ESI, PT, TDS, maker-checker pay runs & Form 16", competitor: "Mature Indian statutory payroll" },
      { dimension: "Hindi self-service", workzen: "English & Hindi (Devanagari) built in", competitor: "Confirm language options on current plan" },
      { dimension: "Security model", workzen: "PostgreSQL RLS + dedicated subdomain + custom domain TLS", competitor: "Standard SaaS tenant isolation" },
    ],
    whySwitch: [
      { title: "One unified HR + Hiring + Performance workspace", desc: "Stop juggling separate ATS and performance spreadsheets alongside payroll. Candidate-to-employee-to-payslip lives in one workspace." },
      { title: "Built for mobile teams across India", desc: "Employees punch in, request leave, check payslips and raise tickets from a fast mobile web experience in English or Hindi." },
      { title: "Instant isolated subdomain", desc: "Sign up and go live at yourcompany.workzenhr.in in seconds with zero sales delay or onboarding tickets." },
    ],
    faqs: [
      {
        q: "How does WorkZen HR compare to greytHR for statutory payroll?",
        a: "WorkZen HR handles PF, ESI, PT, TDS, LWF, gratuity, contractor TDS and Form 16 support using versioned, auditable rule packs with maker-checker pay-run approval.",
      },
      {
        q: "Does WorkZen HR support biometric devices like greytHR?",
        a: "Yes. WorkZen HR includes direct ingestion for ZKTeco/eSSL, Matrix and Hikvision biometric attendance devices.",
      },
    ],
    updated: UPDATED,
  },
  {
    slug: "hrone",
    competitor: "HROne",
    shortName: "HROne",
    metaTitle: "WorkZen HR vs HROne — Pricing, Self-Serve Setup & Feature Comparison (India)",
    metaDescription:
      "Compare WorkZen HR vs HROne for Indian teams: public per-employee INR pricing, free 10-seat Starter plan, self-serve signup, biometric attendance, ID cards and database-level tenant isolation.",
    h1: "WorkZen HR vs HROne",
    summary:
      "HROne positions itself around automation workflows for mid-to-large Indian companies. WorkZen HR delivers fast self-serve onboarding, transparent public INR pricing, built-in employee ID cards, Hindi self-service, and clean maker-checker workflows without long sales cycles.",
    bestForWorkzen:
      "Teams that want to evaluate, configure and launch HRMS independently today — with clear pricing, clean UX and full data portability.",
    bestForCompetitor:
      "Large enterprises seeking custom sales-engineered automation rollouts and dedicated multi-month implementation teams.",
    rows: [
      { dimension: "Onboarding speed", workzen: "Self-serve signup — live subdomain in seconds", competitor: "Demo & sales-assisted implementation" },
      { dimension: "Public pricing", workzen: "Transparent ₹0 / ₹149 / ₹249 / ₹499 per seat", competitor: "Custom sales quotes" },
      { dimension: "Free plan", workzen: "Free forever up to 10 employees", competitor: "No permanent free plan published" },
      { dimension: "Approval workflows", workzen: "Multi-level approval chains + unified Inbox", competitor: "Workflow automation across HR modules" },
      { dimension: "Biometric sync", workzen: "ZKTeco/eSSL, Matrix & Hikvision", competitor: "Supported via integrations" },
      { dimension: "Employee ID cards", workzen: "Templates, issuance, barcode & printable PDF", competitor: "Confirm module availability" },
      { dimension: "Data portability", workzen: "Full CSV export of employees, attendance, leave & payroll", competitor: "Standard export permissions" },
    ],
    whySwitch: [
      { title: "Evaluate without a lengthy sales funnel", desc: "Start directly with the free plan, import your real CSV structure, and verify workflows with your team before spending a rupee." },
      { title: "Clean, fast interface that teams actually adopt", desc: "Zero cluttered menus: nested ERP sidebar, Ctrl/Cmd+K command palette, mobile tab bar and clean empty states keep everyday HR fast." },
      { title: "Transparent billing as headcount grows", desc: "Annual billing gives two months free on Professional and Business tiers, with no hidden per-module surprises." },
    ],
    faqs: [
      {
        q: "Does WorkZen HR include multi-level approvals like HROne?",
        a: "Yes. Leave, expenses and attendance corrections support configurable multi-level approval chains routed through a unified manager Inbox.",
      },
      {
        q: "Can we connect custom domains on WorkZen HR?",
        a: "Yes. Business and Enterprise plans support custom domains such as hr.yourcompany.com with automatic TLS.",
      },
    ],
    updated: UPDATED,
  },
  {
    slug: "rippling",
    competitor: "Rippling HR",
    shortName: "Rippling",
    metaTitle: "WorkZen HR vs Rippling HR — Best India-First HRMS & Payroll Alternative",
    metaDescription:
      "Compare WorkZen HR vs Rippling HR for Indian companies: native INR pricing, built-in PF/ESI/PT/TDS/Form 16 statutory payroll, Hindi ESS, ZKTeco/eSSL biometric sync and fast self-serve setup.",
    h1: "WorkZen HR vs Rippling HR",
    summary:
      "Rippling excels as a global IT + HR + Finance suite priced primarily in USD for US-headquartered companies. WorkZen HR is purpose-built for India — INR billing, native PF/ESI/PT/TDS/LWF/Form 16 payroll, biometric attendance hardware sync, and Hindi employee self-service.",
    bestForWorkzen:
      "India-based companies (and global teams operating Indian entities) that need native Indian statutory payroll, biometric hardware sync and INR pricing.",
    bestForCompetitor:
      "US-headquartered enterprises that prioritize unified global IT/MDM device management and corporate cards alongside US payroll.",
    rows: [
      { dimension: "Primary focus", workzen: "India-first HRMS & statutory payroll", competitor: "US-first global HR, IT & Finance platform" },
      { dimension: "Billing currency", workzen: "Transparent INR (₹0 / ₹149 / ₹249 / ₹499)", competitor: "Primarily USD, modular quote-based pricing" },
      { dimension: "PF, ESI, PT, LWF & Form 16", workzen: "Native versioned Indian statutory rule packs", competitor: "Verify local entity coverage & add-on costs" },
      { dimension: "Biometric attendance devices", workzen: "ZKTeco/eSSL, Matrix & Hikvision direct push", competitor: "Not designed for Indian office biometric terminals" },
      { dimension: "Hindi self-service", workzen: "Built-in English & Hindi (Devanagari)", competitor: "English-first" },
      { dimension: "Free tier", workzen: "Free forever up to 10 employees", competitor: "Paid modular subscriptions" },
      { dimension: "Employee ID cards", workzen: "Built-in badge templates, barcode & PDF print", competitor: "Focused on IT identity / MDM" },
    ],
    whySwitch: [
      { title: "Pay in INR, not USD modular add-ons", desc: "Predictable Indian rupee pricing tailored to Indian team budgets — with no separate IT/Finance bundle fees." },
      { title: "Built for real Indian office operations", desc: "From ZKTeco/eSSL wall-mounted biometrics and shift swaps to ECR exports, PT slabs and Hindi ESS — everything works out of the box." },
      { title: "Zero bloat, faster rollout", desc: "Launch core HR, attendance, leave and payroll in days instead of running a multi-department IT/MDM deployment." },
    ],
    faqs: [
      {
        q: "Is WorkZen HR a good Rippling alternative for Indian startups?",
        a: "Yes — if your team primarily operates in India and wants Indian statutory payroll (PF, ESI, PT and TDS as versioned rule packs), biometric attendance, INR pricing and a free 10-seat Starter plan without USD modular billing.",
      },
      {
        q: "Does WorkZen HR include IT device / MDM management like Rippling?",
        a: "WorkZen HR tracks company asset custody (laptops, ID cards, equipment assigned to employees), though it does not replace dedicated MDM endpoint management tools.",
      },
    ],
    updated: UPDATED,
  },
  {
    slug: "frappe-hr",
    competitor: "Frappe HR",
    shortName: "Frappe HR",
    metaTitle: "WorkZen HR vs Frappe HR — Managed SaaS vs Self-Hosted HRMS (India)",
    metaDescription:
      "Compare WorkZen HR vs Frappe HR: zero-DevOps managed cloud SaaS with automatic TLS, PostgreSQL RLS, versioned Indian statutory payroll and instant subdomain vs self-hosted ERPNext maintenance.",
    h1: "WorkZen HR vs Frappe HR",
    summary:
      "Frappe HR is a respected open-source HRMS built on the Frappe/ERPNext framework, ideal for teams willing to host, upgrade and customize Python/MariaDB infrastructure. WorkZen HR gives Indian teams a managed, zero-DevOps cloud SaaS with automatic upgrades, curated statutory rule packs and instant workspace setup.",
    bestForWorkzen:
      "Teams without a dedicated DevOps/ERPNext team who want automatic statutory updates, managed backups, TLS security, polished UX and predictable INR SaaS pricing.",
    bestForCompetitor:
      "Organizations with in-house engineers that explicitly require self-hosted source-code customization on top of ERPNext.",
    rows: [
      { dimension: "Hosting & maintenance", workzen: "Fully managed cloud SaaS — zero DevOps", competitor: "Self-hosted (or paid Frappe Cloud setup)" },
      { dimension: "Setup time", workzen: "Seconds (instant subdomain + TLS)", competitor: "Hours to days for site setup, SSL & backups" },
      { dimension: "Indian statutory updates", workzen: "Curated & versioned PF/ESI/PT/TDS rule packs", competitor: "Manual app updates & configuration checks" },
      { dimension: "Free plan", workzen: "Free forever up to 10 employees (hosted)", competitor: "Open-source software free; infra/ops cost applies" },
      { dimension: "Biometric sync", workzen: "Built-in ZKTeco/eSSL, Matrix & Hikvision", competitor: "Requires separate sync scripts/agents" },
      { dimension: "Employee ID cards", workzen: "Built-in templates, issuance & PDF print", competitor: "Custom print format setup required" },
      { dimension: "Tenant isolation", workzen: "PostgreSQL row-level security per workspace", competitor: "Separate site bench per tenant" },
    ],
    whySwitch: [
      { title: "Zero server bills or upgrade emergencies", desc: "No Docker upgrades, SSL renewals, database migrations or broken Python bench environments — WorkZen HR handles infrastructure end to end." },
      { title: "Built-in biometric push without middleware scripts", desc: "Connect ZKTeco/eSSL, Matrix and Hikvision devices directly instead of maintaining a separate cron script or local PC bridge." },
      { title: "Modern, focused HR workspace", desc: "Your employees get a clean, purpose-built HR experience without navigating an accounting/ERP shell." },
    ],
    faqs: [
      {
        q: "Is WorkZen HR easier to run than self-hosted Frappe HR?",
        a: "Yes. With WorkZen HR there is no server to provision, patch or back up — signup gives you a live isolated workspace with TLS, backups and statutory updates handled for you.",
      },
      {
        q: "What if we outgrow WorkZen HR's free plan?",
        a: "Upgrade to Professional (₹149/employee/month), Business (₹249), or Enterprise (₹499), or export all your data to CSV at any time.",
      },
    ],
    updated: UPDATED,
  },
];

export function findComparison(slug: string): ComparisonPage | undefined {
  return COMPARISONS.find((c) => c.slug === slug);
}
