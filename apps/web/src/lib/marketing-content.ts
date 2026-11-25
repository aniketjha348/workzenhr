// Static marketing content shared between the landing page (client) and the
// structured-data JSON-LD in src/app/page.tsx (server). Plain data module —
// no "use client" — so server components can import real values.
export const FAQS = [
  { q: "Who is WorkZenHR for?", a: "It is built for Indian organizations that need HR, attendance, leave and payroll in one system. Small teams can use the free Starter plan up to 10 employees. Companies that run payroll usually start with Professional; growing teams add recruitment and performance on Business." },
  { q: "How much does it cost?", a: "Starter is free for up to 10 employees. Professional is ₹45 per employee per month, Business is ₹75, and Enterprise is ₹99. Annual billing gives two months free. Prices exclude 18% GST." },
  { q: "Can I try it before paying?", a: "Yes. Starter is free forever for up to 10 employees, with no credit card required. You can set up employee records, attendance, leave and self-service before deciding whether you need payroll or another paid module. For a guided walkthrough, book a live demo." },
  { q: "What does Indian payroll compliance include?", a: "The engine handles EPF, ESIC, professional tax, TDS, gratuity and LWF through versioned rule sets. Each payslip records the exact rule version used, so you can trace a number back to the configuration that produced it. Slabs change by fiscal year, so a payroll compliance review is still recommended before go-live." },
  { q: "Can employees see each other's salary data?", a: "No. Payroll visibility is a separate permission from general HR access. Employees can only view their own payslips through self-service, and roles like managers or recruiters have no payroll access at all." },
  { q: "How does multi-tenancy work?", a: "Each organization gets an isolated workspace addressed as {slug}.workzenhr.in. Tenant identity is resolved server-side from your authenticated session, never from URLs or client-supplied IDs. Every database record carries a tenant scope and tenant-aware constraints." },
  { q: "Can we import and export data?", a: "Yes. You can import employees from CSV and export the employee directory, attendance and reports from the UI. Data stays in a standard relational schema you control." },
  { q: "What support is included?", a: "Starter includes community support. Professional includes email support, Business gets priority support, and Enterprise includes a dedicated success manager with an uptime SLA." },
]
