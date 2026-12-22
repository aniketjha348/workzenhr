// Single source for the marketing FAQ: rendered by the accordion UI and
// mirrored into FAQPage JSON-LD (layout.tsx) + the no-JS fallback (page.tsx).
export const MARKETING_FAQS = [
  {
    q: "How is my organization's data isolated from others?",
    a: "Every organization is a separate tenant with its own workspace, user directory and access control, reachable only at its own subdomain. Employee records, payroll inputs and documents are scoped to your tenant at the database layer — one company's admins can never query another's data, and permissions are re-checked on every request, not just at login.",
  },
  {
    q: "How do subdomains and custom domains work?",
    a: "When you sign up you choose a workspace slug — for example acme.workzenhr.in — and that isolated workspace is live within seconds. Business and Enterprise plans can point a custom domain such as hr.yourcompany.com at WorkZen, with TLS provisioned automatically.",
  },
  {
    q: "How does WorkZen HR handle Indian statutory rule changes?",
    a: "Statutory components — PF, ESI, professional tax and TDS — are modeled as configurable, versioned rule sets rather than hard-coded formulas. Our team reviews every rule change against official notifications and versions it before it reaches production, so any payslip can be traced back to the exact rule set that produced it. WorkZen HR does not promise compliance outcomes; your company and its advisor review and file final returns.",
  },
  {
    q: "Can we export our data if we ever leave?",
    a: "Yes. Administrators can export employees, attendance, leave and payroll data to CSV at any time, and every stored document is individually downloadable. Your data is yours — we do not believe in lock-in.",
  },
  {
    q: "What does the free plan include?",
    a: "The Starter plan is free forever: employee management, attendance and leave, announcements and employee self-service for up to 10 employees. Paid plans add payroll, recruitment, performance, documents and more — upgrade whenever you need them, and nothing is ever deleted without notice.",
  },
  {
    q: "Can we migrate from spreadsheets or another HRMS?",
    a: "Yes. WorkZen's import wizard maps your existing CSV columns to employee fields, validates each row and shows a preview before anything is committed. If you're moving over from another HRMS, our team will help you plan and run the migration end to end.",
  },
] as const;
