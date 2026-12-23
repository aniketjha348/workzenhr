// WorkZen HR — first-party brand entity facts (issue #68).
//
// Single source of truth for the About, Contact and Product evidence pages
// and their structured data. Only verified, code-backed facts belong here:
// never add company registration numbers, street addresses, customer names,
// ratings, awards or certifications that the business has not supplied.

import { SITE_URL } from "@/config/app";

/** Shared Open Graph/Twitter image served by src/app/opengraph-image.tsx. */
export const SOCIAL_IMAGE = {
  url: `${SITE_URL}/opengraph-image`,
  width: 1200,
  height: 630,
  alt: "WorkZen HR — HR, payroll and people ops in one platform",
} as const;

export const BRAND = {
  name: "WorkZen HR",
  alternateName: "WorkZen HR India",
  domain: "workzenhr.in",
  siteUrl: SITE_URL,
  orgId: `${SITE_URL}/#org`,
  websiteId: `${SITE_URL}/#website`,
  supportEmail: "support@workzenhr.in",
  country: "India",
  countryCode: "IN",
  languages: ["English", "Hindi"],
  category: "HRMS software",
} as const;

/** "Who we are" facts rendered on /about. */
export const ABOUT_FACTS: { label: string; value: string }[] = [
  { label: "Product", value: "WorkZen HR — cloud HRMS software built for Indian companies" },
  { label: "Official website", value: "workzenhr.in" },
  { label: "Primary market", value: "India — Indian payroll, statutory rules and compliance exports" },
  { label: "Product ownership", value: "WorkZen HR is a first-party product operated at workzenhr.in" },
  { label: "Support channel", value: "support@workzenhr.in" },
  { label: "Languages", value: "English; Hindi (Devanagari) for employee self-service" },
];

export const ABOUT_SECTIONS: { heading: string; body: string[] }[] = [
  {
    heading: "What WorkZen HR is",
    body: [
      "WorkZen HR is a cloud HRMS for Indian organisations. It brings employee records, attendance, leave, payroll, recruitment, performance, expenses, documents and approvals into one workspace so the same employee record flows through every module instead of being re-keyed in spreadsheets.",
      "Each organisation gets its own isolated workspace on its own subdomain (for example acme.workzenhr.in). Data is scoped per tenant at the database layer with PostgreSQL row-level security, and permissions are re-checked on every request.",
    ],
  },
  {
    heading: "How we build for India",
    body: [
      "Indian statutory payroll is not bolted on from a global template. Provident Fund, ESI, professional tax, TDS, LWF, gratuity provision and statutory bonus are modelled as configurable, versioned rule sets reviewed against official notifications, so any payslip can be traced to the exact rule set that produced it.",
      "Employee self-service runs in English and Hindi, uses en-IN date and number formatting, and is designed to work on a phone first: attendance punch, leave requests, work-from-home requests, payslips, tax declarations and the approval inbox are all reachable from the mobile bottom navigation.",
    ],
  },
  {
    heading: "What we make available to customers",
    body: [
      "Administrators can export employees, attendance, leave and payroll data to CSV at any time. The CSV import wizard maps existing spreadsheet columns to employee fields with validation and a preview before anything is committed.",
      "Every plan starts with a free tier for up to 10 employees; paid plans unlock payroll, recruitment, performance, documents and advanced controls. Current prices are published on the pricing page.",
    ],
  },
  {
    heading: "Official brand and non-affiliation",
    body: [
      "WorkZen HR's official domain is workzenhr.in. We are not affiliated with any other company, product or website that uses a similar name, including workzenhr.com or any third-party \"WorkZen\" HR brand.",
      "This page lists only first-party facts that we can verify. We do not publish invented customer logos, testimonials, review ratings, awards or compliance certifications.",
    ],
  },
];

export const CONTACT_CHANNELS: {
  title: string;
  description: string;
  actionLabel: string;
  href: string;
}[] = [
  {
    title: "Support, billing and onboarding",
    description:
      "Email is the official support channel for existing customers and for anything about billing, implementation, migration or data requests.",
    actionLabel: BRAND.supportEmail,
    href: `mailto:${BRAND.supportEmail}`,
  },
  {
    title: "Book a product demo",
    description:
      "See the tenant workspace and employee self-service with your own workflow. The demo form asks for your work email and company details.",
    actionLabel: "Open the demo request form",
    href: "/demo",
  },
  {
    title: "Start a workspace yourself",
    description:
      "Create an isolated workspace on a free plan for up to 10 employees — no credit card required.",
    actionLabel: "Start free",
    href: "/signup",
  },
  {
    title: "Privacy and data processing",
    description:
      "Read how personal data is handled under India's DPDP Act, 2023, what our security controls are, and the data processing agreement available to customers.",
    actionLabel: "Read the DPA",
    href: "/dpa",
  },
];

export const EVIDENCE_SECTIONS: { heading: string; intro: string; items: { title: string; detail: string }[] }[] = [
  {
    heading: "HR and employee records",
    intro: "Documented from the modules that ship in the workspace today.",
    items: [
      { title: "Employee directory and org chart", detail: "Profile sections, custom fields, departments, teams, locations and designations, with CSV import and export." },
      { title: "Onboarding and lifecycle", detail: "Offer letters, preboarding, onboarding, probation reviews, exits and full-and-final settlement records." },
      { title: "Documents and assets", detail: "Private tenant-prefixed document storage with visibility-scoped downloads and access logs; asset allocation and custody tracking." },
      { title: "Approvals", detail: "Configurable multi-level approval chains for leave, expenses, attendance corrections and work-from-home requests, with an actionable unified inbox." },
    ],
  },
  {
    heading: "Time and attendance",
    intro: "What the attendance module actually does in this release.",
    items: [
      { title: "Web punch and shifts", detail: "Check-in/out, shift templates and assignments, weekly off and holiday calendar, and an employee schedule view." },
      { title: "Corrections and work from home", detail: "Punch-correction requests with approval chains; work-from-home requests with server-enforced policy limits, holiday-aware working-day counts and leave conflict checks." },
      { title: "Biometric ingestion", detail: "Device connectors for ZKTeco/eSSL, Matrix and Hikvision with mapping, raw event audit and failed-event visibility." },
    ],
  },
  {
    heading: "Payroll and Indian statutory scope",
    intro: "Scope of the payroll module, stated without unsupported compliance guarantees.",
    items: [
      { title: "Pay runs", detail: "Salary templates and structures, monthly pay runs with maker-checker approval, payslips, loans and advances, and contractor payments with TDS." },
      { title: "Statutory components", detail: "PF, ESI, professional tax, TDS, LWF, gratuity provision and statutory bonus as configurable, versioned rule sets; filing-ready ECR/ESI/PT export files and Form 16 support." },
      { title: "Auditability", detail: "Any payslip can be traced back to the exact statutory rule version that produced it." },
    ],
  },
  {
    heading: "Security, data protection and operations",
    intro: "Controls that are implemented in the product today.",
    items: [
      { title: "Tenant isolation", detail: "One workspace per organisation on its own subdomain, with PostgreSQL row-level security and permissions re-checked on every request." },
      { title: "Authentication and audit", detail: "Session-based authentication with optional multi-factor authentication, role-based permissions and an append-only tenant audit log." },
      { title: "Data portability", detail: "Administrators can export employees, attendance, leave and payroll data to CSV at any time, and stored documents are individually downloadable." },
    ],
  },
];

export const EVIDENCE_LIMITS: string[] = [
  "We do not claim independent ratings, awards, certifications or customer testimonials that have not been published with permission.",
  "Statutory rules are configurable and reviewed against official notifications; customers remain responsible for reviewing final filings with their advisors.",
  "Plan entitlements differ between the free Starter tier and paid plans — the pricing page is the authoritative list of what each plan includes.",
  "Features listed on this page describe the current release; release notes and support can confirm anything that is not covered here.",
];

export function organizationJsonLd() {
  return {
    "@type": "Organization",
    "@id": BRAND.orgId,
    name: BRAND.name,
    alternateName: BRAND.alternateName,
    url: BRAND.siteUrl,
    logo: `${BRAND.siteUrl}/icon-512.png`,
    description:
      "HRMS software in India — employee records, attendance, leave, payroll, recruitment and performance for Indian companies.",
    areaServed: { "@type": "Country", name: BRAND.country },
    contactPoint: {
      "@type": "ContactPoint",
      contactType: "customer support",
      email: BRAND.supportEmail,
      availableLanguage: BRAND.languages,
      areaServed: BRAND.countryCode,
    },
  };
}

/**
 * SoftwareApplication entity for WorkZen HR. Offers come from the published
 * plan catalogue (free Starter up to 10 employees; paid per-employee/month
 * tiers) so answer engines get explicit INR facts. Keep in sync with
 * PLAN_CATALOG_FALLBACK / the public plans API.
 */
export function softwareApplicationJsonLd(offers?: readonly { name: string; price: number; maxEmployees?: number }[]) {
  const offerList =
    offers && offers.length > 0
      ? offers.map((plan) => ({
          "@type": "Offer",
          name: `${BRAND.name} ${plan.name}`,
          price: plan.price,
          priceCurrency: "INR",
          category: plan.price === 0 ? "free" : "paid",
          ...(plan.maxEmployees ? { eligibilityRestriction: `Up to ${plan.maxEmployees} employees` } : {}),
        }))
      : undefined;
  return {
    "@type": "SoftwareApplication",
    "@id": `${BRAND.siteUrl}/#software`,
    name: BRAND.name,
    alternateName: BRAND.alternateName,
    url: BRAND.siteUrl,
    applicationCategory: "BusinessApplication",
    applicationSubCategory: "Human Resource Management System",
    operatingSystem: "Web",
    softwareVersion: "2.2",
    inLanguage: ["en-IN", "hi-IN"],
    description:
      "WorkZen HR (workzenhr.in) is a self-serve Indian HRMS and payroll software for small and medium businesses: employee records, attendance, leave, PF/ESI/PT/TDS payroll, recruitment, performance and documents.",
    featureList: [
      "Employee records and org chart",
      "Attendance management with biometric ingestion (ZKTeco/eSSL, Matrix, Hikvision)",
      "Leave management, accruals and multi-level approvals",
      "Indian payroll with PF, ESI, professional tax, TDS, LWF, gratuity and Form 16",
      "Recruitment and onboarding",
      "Performance reviews, goals and 360 feedback",
      "Documents with access logs and employee ID cards",
      "Employee self-service in English and Hindi",
    ],
    availableOnLocale: "en-IN",
    areaServed: { "@type": "Country", name: BRAND.country },
    publisher: { "@id": BRAND.orgId },
    ...(offerList ? { offers: offerList } : {}),
  };
}

export function brandWebPageJsonLd(input: {
  path: string;
  name: string;
  description: string;
  type?: "AboutPage" | "ContactPage" | "WebPage";
}) {
  return {
    "@context": "https://schema.org",
    "@type": input.type ?? "WebPage",
    "@id": `${BRAND.siteUrl}${input.path}#page`,
    url: `${BRAND.siteUrl}${input.path}`,
    name: input.name,
    description: input.description,
    about: { "@id": BRAND.orgId },
    isPartOf: { "@id": BRAND.websiteId },
    publisher: { "@id": BRAND.orgId },
    inLanguage: "en-IN",
  };
}

/**
 * Plain-text product definition (AEO): one self-contained sentence pair that
 * search engines and AI answer engines can quote verbatim. Rendered as a
 * visible paragraph on the home page (not sr-only): a definition that only
 * exists for crawlers is a trust risk, and visible copy is what gets cited.
 */
export const PRODUCT_DEFINITION =
  "WorkZen HR (workzenhr.in) is a self-serve Indian HRMS and payroll software built for small and medium businesses. " +
  "It covers employee records, attendance with biometric device sync, leave, Indian payroll (PF, ESI, professional tax, TDS), " +
  "recruitment, performance and documents, with employee self-service in English and Hindi.";

export const PRODUCT_DEFINITION_FACTS: { label: string; value: string }[] = [
  { label: "Official website", value: "workzenhr.in" },
  { label: "Built for", value: "Indian SMEs, 10 to 1000+ employees" },
  { label: "Free plan", value: "Free forever for up to 10 employees, no credit card" },
  { label: "Paid plans", value: "From ₹149 per employee/month (₹149 / ₹249 / ₹499 tiers)" },
  { label: "Indian payroll", value: "PF, ESI, professional tax, TDS, LWF, gratuity, Form 16" },
  { label: "Biometric sync", value: "ZKTeco/eSSL, Matrix and Hikvision devices" },
  { label: "Languages", value: "English and Hindi employee self-service" },
];

/** Verified contact surface facts shared by the Contact page and llms.txt. */
export const CONTACT_PAGE_FAQ: { q: string; a: string }[] = [
  {
    q: "What is the official support email?",
    a: "support@workzenhr.in is the official channel for product support, billing, onboarding and data requests.",
  },
  {
    q: "Is there a phone support line?",
    a: "No phone line is published. Email support@workzenhr.in and the team will respond and arrange a call where needed.",
  },
  {
    q: "How is WorkZen HR related to workzenhr.com?",
    a: "It is not. WorkZen HR operates only at workzenhr.in and is not affiliated with workzenhr.com or any other similarly named business.",
  },
  {
    q: "Where can I see what the product actually does?",
    a: "The product evidence page lists current module functionality, plan limits, security controls and Indian payroll scope without marketing claims.",
  },
];
