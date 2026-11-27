// Static marketing content shared between the landing page (client) and the
// structured-data JSON-LD in src/app/page.tsx (server). Plain data module —
// no "use client" — so server components can import real values.
export const FAQS = [
  { q: "What is WorkZenHR?", a: "WorkZenHR is an Indian HRMS and payroll platform for employee records, organisation structure, attendance, leave, payroll, reports and employee self-service. Each organisation gets its own isolated workspace." },
  { q: "Which HR operations can it manage?", a: "You can manage employee profiles, departments and designations, shifts, attendance punches and corrections, leave types and balances, approvals, payroll runs, payslips, documents, announcements, recruitment and performance reviews." },
  { q: "Does it support employee self-service?", a: "Yes. Employees can view attendance, apply for leave, check balances, see announcements and holidays, and access published payslips through web and mobile self-service." },
  { q: "How does attendance management work?", a: "Employees can punch in and out from the web or mobile app. Mobile punches can capture GPS location and an optional selfie. WorkZenHR applies shift timings, grace periods, holiday rules and manager-reviewed corrections before attendance feeds payroll." },
  { q: "Does it support Indian payroll?", a: "Yes. Payroll runs calculate EPF, ESIC, professional tax, TDS, gratuity and LWF from configurable, effective-dated rule sets. Payslips and statutory worksheets can be exported. Verify rates against current circulars before go-live." },
  { q: "Can multiple branches be managed?", a: "Yes. Employees, departments, shifts and attendance can be organised across teams and locations. Geofences can be configured for multiple office locations, and reports remain scoped to your organisation." },
  { q: "How can a company get started?", a: "Create a Starter workspace free for up to 10 employees, import your team from CSV, configure shifts and leave types, then add payroll when you are ready. A guided demo is available for teams that want help with setup." },
  { q: "How is employee data protected?", a: "Workspaces are isolated by authenticated tenant context. Role-based permissions control who can view salaries, approve leave and run payroll. Audit logs record changes, and tenant-facing queries are scoped server-side on every request." },
]
