// Static marketing content shared between the landing page (client) and the
// structured-data JSON-LD in src/app/page.tsx (server). Plain data module —
// no "use client" — so server components can import real values.
export const FAQS = [
  { q: "Do I need a biometric device?", a: "No. Employees can punch from the web or the mobile app with GPS and an optional selfie. If you already have a biometric device, connect its punches through the attendance API instead of replacing your setup." },
  { q: "What does the free plan include?", a: "Starter is free forever for up to 10 employees. It covers employee records, the org chart, daily attendance, leave, documents, announcements and employee self-service on web and mobile. Add paid modules only when you need payroll, advanced attendance, reports, recruitment or performance." },
  { q: "How much does payroll cost?", a: "Professional is ₹45 per employee per month and includes Indian payroll, versioned EPF, ESIC, professional tax and TDS rules, payslips, shifts and reports. Business is ₹75 and adds recruitment and performance. Annual billing gives two months free. Prices exclude 18% GST." },
  { q: "Can staff mark attendance from their phone?", a: "Yes. The mobile app records GPS check-in and check-out, an optional selfie, and the exact location on every punch. Managers can set a geofence so punches are accepted only inside a configured office radius." },
  { q: "What happens if someone marks a proxy punch?", a: "Selfie punches, GPS capture and geofencing make casual proxy punching visible. Every punch is audited, and managers can review or correct exceptions before the month is locked for payroll." },
  { q: "Do I need a payroll consultant?", a: "No. You answer plain questions such as the employee's state and tax regime. WorkZenHR applies the configured statutory rules and shows the calculation line by line. A compliance review is still recommended before go-live because slabs change by fiscal year." },
  { q: "How long does setup take?", a: "Create a workspace, add your team from a CSV and set your shifts and leave types. Most teams can run their first payroll in the first month. A guided demo is available if you want help with the setup." },
]
