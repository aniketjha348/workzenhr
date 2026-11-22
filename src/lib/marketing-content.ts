// Static marketing content shared between the landing page (client) and the
// structured-data JSON-LD in src/app/page.tsx (server). Plain data module —
// no "use client" — so server components can import real values.
export const FAQS = [
  { q: "How does multi-tenancy work?", a: "Each organization gets an isolated workspace addressed as {slug}.workzenhr.io. Tenant identity is resolved server-side from your authenticated session — never from URLs or client-supplied IDs — and every database record carries a tenant scope with tenant-aware unique constraints." },
  { q: "Is the payroll engine compliant with Indian regulations?", a: "The engine implements EPF, ESIC, professional tax and TDS as versioned, tenant-level configuration rather than hardcoded rates. Default configs ship with current FY values, and the product requires a payroll compliance review before production go-live since slabs change every fiscal year." },
  { q: "Can employees see each other's salary data?", a: "No. Payroll visibility is a separate permission from general HR access. Employees can only view their own payslips through self-service, and roles like managers or recruiters have no payroll access at all." },
  { q: "What happens during provisioning?", a: "Creating an organization provisions the tenant, initializes configuration (leave types, statutory rules, shifts), creates the owner account and sends a verification email — all inside a single database transaction so failures never leave a half-created workspace." },
  { q: "How do invitations work?", a: "Owners and HR admins invite employees by email with a role. Invited users receive a temporary password that must be changed at first login, and sessions are invalidated on suspension or password reset." },
  { q: "Can we export our data?", a: "Yes — the employee directory, attendance and reports export to CSV directly from the UI, and all data lives in a standard relational schema you fully own." },
]
