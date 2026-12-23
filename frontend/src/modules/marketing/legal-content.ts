// Public legal & trust content rendered by `ui/LegalPage.tsx`
// (/privacy, /terms, /security, /dpa).
//
// TEMPLATE NOTICE (code-level, not shown as a banner): this is a
// plain-language starting point for an Indian HR SaaS. Counsel should review
// and the placeholders ([…]) must be completed before go-live.
// The contact address and governing details are centralised here so every
// page updates together.
export const LEGAL_CONTACT_EMAIL = "support@workzenhr.in";
export const LEGAL_LAST_UPDATED = "23 December 2026";
/** ISO form of LEGAL_LAST_UPDATED for sitemap lastmod values. */
export const LEGAL_LAST_UPDATED_ISO = "2026-12-23";

export type LegalDocKey = "privacy" | "terms" | "security" | "dpa";

export interface LegalSection {
  heading: string;
  paragraphs?: string[];
  bullets?: string[];
}

export interface LegalDocument {
  title: string;
  summary: string;
  updated: string;
  sections: LegalSection[];
}

const RETENTION_NOTE =
  "Processed demo requests are anonymised after 180 days by default (configurable by the platform operator); active leads, legal holds and records required by law are excluded.";

export const LEGAL_DOCUMENTS: Record<LegalDocKey, LegalDocument> = {
  privacy: {
    title: "Privacy Policy",
    summary: "How WorkZen HR collects, uses, stores and deletes personal data under India's DPDP Act, 2023.",
    updated: LEGAL_LAST_UPDATED,
    sections: [
      {
        heading: "Who we are",
        paragraphs: [
          "WorkZen HR (“we”) provides cloud HR and payroll software to organisations (“customers”). For the employee data a customer enters into its workspace, the customer is the Data Fiduciary and WorkZen HR acts as its Data Processor. For our own website visitors, demo leads and account administrators, WorkZen HR is the Data Fiduciary.",
        ],
      },
      {
        heading: "What we collect",
        bullets: [
          "Account and contact data: name, work email, phone, company, role.",
          "Employee data uploaded by a customer: identity and contact details, employment, attendance, leave, salary and statutory identifiers (PAN, UAN, ESIC), bank details required for payroll.",
          "Technical data: IP address, device and browser metadata, security and audit logs.",
          "Marketing data: demo requests and correspondence.",
        ],
      },
      {
        heading: "Why we use it",
        bullets: [
          "To provide the service: run payroll, compute statutory deductions, generate payslips and filing-ready exports.",
          "To secure the service: authentication, rate limiting, abuse prevention, audit trails.",
          "To support customers and respond to requests.",
          "To meet legal obligations and enforce our agreements.",
        ],
        paragraphs: ["We do not sell personal data or use it for third-party advertising."],
      },
      {
        heading: "Cookies and similar technologies",
        bullets: [
          "Strictly necessary cookies only: a session cookie keeps you signed in, and a CSRF token cookie is read by the web client to protect state-changing requests. The service cannot work without them.",
          "We do not set advertising, cross-site tracking or third-party analytics cookies, so there is no non-essential cookie to opt in to or out of.",
          "Appearance preferences (theme, font, density) are stored in your browser's local storage, not in cookies.",
          "The web app may install a service worker that caches static app assets for offline use; it never caches HR or payroll API responses. You can clear it from your browser settings.",
          "Most browsers let you block or delete cookies, but blocking strictly necessary cookies prevents sign-in.",
        ],
      },
      {
        heading: "Retention",
        paragraphs: [
          "Customer data is retained for the subscription term and deleted or returned on request after termination, subject to legal retention duties. " + RETENTION_NOTE,
        ],
      },
      {
        heading: "Your rights",
        paragraphs: [
          "Data principals may request access, correction, erasure and grievance redressal. Employees should normally raise requests with their employer (the Data Fiduciary); we assist customers in fulfilling them. Contact us at " + LEGAL_CONTACT_EMAIL + ".",
        ],
      },
      {
        heading: "Security, sharing and transfers",
        paragraphs: [
          "Data is encrypted in transit, isolated per customer workspace at the application and database layers, and accessed on a least-privilege basis with audit logging. We share data only with sub-processors that support the service (hosting, email delivery), professional advisers where required, or authorities when legally compelled. See the Security page for details.",
        ],
      },
      {
        heading: "Contact and grievance redressal",
        paragraphs: [
          "For privacy questions, data-principal requests or grievances, contact " + LEGAL_CONTACT_EMAIL + ". Employees should normally raise requests with their employer first, because the employer is the Data Fiduciary for workspace data. We may need to verify your identity before acting on a request.",
        ],
      },
      {
        heading: "Changes to this policy",
        paragraphs: [
          "We update this policy when our processing changes. The current version and its date are always published on this page. Material changes are announced in the product or by email to account administrators.",
        ],
      },
    ],
  },
  terms: {
    title: "Terms of Service",
    summary: "The agreement governing use of WorkZen HR by customer organisations and their authorised users.",
    updated: LEGAL_LAST_UPDATED,
    sections: [
      {
        heading: "The service",
        paragraphs: [
          "WorkZen HR provides cloud HR, attendance, leave, payroll and related software. Features depend on the plan and modules a customer subscribes to. The service is provided on a subscription basis for the term in the order form or checkout.",
        ],
      },
      {
        heading: "Accounts and access",
        bullets: [
          "Customers are responsible for their users, credentials and the accuracy of data they upload.",
          "Access is role-based; the customer's administrator manages users and permissions.",
          "You must not attempt to access another organisation's workspace, bypass authorisation, or disrupt the service.",
        ],
      },
      {
        heading: "Customer data",
        paragraphs: [
          "The customer owns its data. We process it only to provide the service, secure it, or as instructed in the Data Processing Agreement. Customers must have a lawful basis to upload employee data.",
        ],
      },
      {
        heading: "Payments and taxes",
        paragraphs: [
          "Fees are billed as per the selected plan (monthly or annual, seats and modules). Indian taxes are added as applicable. Overdue amounts may lead to suspension after notice.",
        ],
      },
      {
        heading: "Payroll and compliance outputs",
        paragraphs: [
          "WorkZen HR computes payslips and filing-ready exports from the statutory configuration and data provided. The software is a tool: the customer remains responsible for its statutory filings, deposits and the correctness of its configured rates. The software does not file returns on the customer's behalf.",
        ],
      },
      {
        heading: "Availability, liability and termination",
        paragraphs: [
          "We aim to operate the service continuously with planned maintenance windows. To the extent permitted by law, our aggregate liability for a claim is limited to the fees paid for the service in the twelve months before the claim; indirect or consequential losses are excluded. Either party may terminate for material breach after a cure period. On termination, customer data is available for export for a stated period and then deleted, subject to legal retention.",
        ],
      },
      {
        heading: "Governing law",
        paragraphs: ["These terms are governed by the laws of India, with the courts of competent jurisdiction in India having exclusive jurisdiction."],
      },
    ],
  },
  security: {
    title: "Security",
    summary: "How WorkZen HR protects customer data: isolation, access control, encryption, logging and backups.",
    updated: LEGAL_LAST_UPDATED,
    sections: [
      {
        heading: "Tenant isolation",
        paragraphs: [
          "Every customer workspace is a separate tenant. API requests resolve the tenant from the authenticated session and host, never from client-supplied ids; database access runs under row-level security scoped to the tenant, with cross-tenant ids returning 404.",
        ],
      },
      {
        heading: "Access control",
        bullets: [
          "Role-based permissions (owner, HR, payroll, finance, manager, employee) enforced on the server for every route.",
          "Sensitive payroll data behind dedicated permissions (salary read, payroll processing, approval).",
          "Segregation of duties: the person who submits a payroll run cannot approve it.",
          "Platform administration is isolated on a separate host with its own authentication domain.",
        ],
      },
      {
        heading: "Data protection",
        bullets: [
          "Encryption in transit (TLS) and hashed passwords (never reversible).",
          "Uploaded documents served only after authorisation and visibility checks.",
          "Audit logs for administrative and financial actions; append-only by design.",
          "Regular database backups with documented restore drills.",
        ],
      },
      {
        heading: "Responsible disclosure",
        paragraphs: [
          "Report a suspected vulnerability to " + LEGAL_CONTACT_EMAIL + " with steps to reproduce. Please do not access other users' data, degrade the service, or publish details before we have had a chance to fix the issue.",
        ],
      },
    ],
  },
  dpa: {
    title: "Data Processing Agreement",
    summary: "A summary of the processor terms that apply when WorkZen HR processes employee data for a customer.",
    updated: LEGAL_LAST_UPDATED,
    sections: [
      {
        heading: "Roles and scope",
        paragraphs: [
          "The customer is the Data Fiduciary; WorkZen HR is the Data Processor for the employee and payroll data processed in its workspace. The customer instructs processing through the product's configuration and support requests. We process only to provide, secure and support the service.",
        ],
      },
      {
        heading: "Sub-processors",
        paragraphs: [
          "We use sub-processors for infrastructure hosting, email delivery and payments. A current list is available on request. We remain responsible for their performance and impose equivalent data-protection obligations.",
        ],
      },
      {
        heading: "Security measures",
        paragraphs: [
          "Tenant-isolated, least-privilege access; encrypted transport; audit logging; secure development and backup practices. Details are summarised on the Security page.",
        ],
      },
      {
        heading: "Breach notification",
        paragraphs: [
          "We notify the customer without undue delay after becoming aware of a personal-data breach affecting its workspace, with the information available to us at that time, and assist with the customer's own notifications to the Data Protection Board and affected principals.",
        ],
      },
      {
        heading: "Return and deletion",
        paragraphs: [
          "On termination or on request, customer data is returned in an exportable form and then deleted from production within a stated window, except where law requires retention. Backup copies rotate out within the backup retention period.",
        ],
      },
      {
        heading: "Audit and assistance",
        paragraphs: [
          "We provide the information reasonably needed for the customer's DPDP compliance and assist with data-principal requests, impact assessments and consultations with the Data Protection Board, taking into account the nature of the processing.",
        ],
      },
    ],
  },
};

/** Marketing routes that render a legal document, in display order. */
export const LEGAL_ROUTES: { key: LegalDocKey; path: string; label: string }[] = [
  { key: "privacy", path: "/privacy", label: "Privacy" },
  { key: "terms", path: "/terms", label: "Terms" },
  { key: "security", path: "/security", label: "Security" },
  { key: "dpa", path: "/dpa", label: "DPA" },
];
