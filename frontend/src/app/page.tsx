import AppRoot from "@/components/layout/AppRoot";
import { MARKETING_FAQS } from "@/modules/marketing/ui/sections/faq-data";

// Cache Components checkpoint: this SPA shell is a client app (Splash gate
// + custom router) with no server-rendered content to prerender. Opt the
// segment out of instant-navigation validation per bundled docs
// (app/api-reference/file-conventions/route-segment-config/instant.md).
export const instant = false;

export default function Home() {
  return (
    <>
      <AppRoot />
      {/*
        No-JS fallback: crawlers and AI answer engines that do not execute
        this SPA otherwise see only the loading splash. The content below
        is the same marketing copy the app renders after hydration, served
        only to clients without JavaScript.
      */}
      <noscript>
        <main>
          <h1>WorkZen HR — HRMS software in India</h1>
          <p>
            WorkZen HR is cloud HRMS software in India that unifies employee records, attendance, leave,
            payroll with PF, ESI, professional tax and TDS, recruitment, performance and documents in one
            secure workspace. Every organization gets its own subdomain with database-level tenant isolation.
          </p>
          <h2>HRMS features</h2>
          <ul>
            <li>Employee records, org chart, departments, teams and locations</li>
            <li>Attendance management: web punch, shifts, corrections with approval chains, biometric device ingestion (ZKTeco/eSSL, Matrix, Hikvision)</li>
            <li>Leave management: types, policies, accruals, carry-forward, balances and team calendar</li>
            <li>Payroll software for India: salary templates and structures, pay runs with maker-checker approval, payslips, loans, contractors, PF/ESI/PT/TDS statutory calculations and ECR/ESI/PT exports</li>
            <li>Recruitment: jobs, candidates, interviews and public careers pages</li>
            <li>Performance reviews and goals</li>
            <li>Documents with access logs, expenses, assets and lifecycle (offers, preboarding, onboarding, probation, exits)</li>
          </ul>
          <h2>HRMS pricing in India</h2>
          <ul>
            <li>Starter — ₹0 per employee per month, free forever, up to 10 employees (employee management, attendance, leave, announcements, self-service)</li>
            <li>Professional — ₹149 per employee per month (adds payroll, recruitment, performance and documents)</li>
            <li>Business — ₹249 per employee per month</li>
            <li>Enterprise — ₹499 per employee per month</li>
          </ul>
          <p>Prices are exclusive of taxes. Annual billing for Professional and Business is at ten months&rsquo; price.</p>
          <h2>Frequently asked questions</h2>
          {MARKETING_FAQS.map((faq) => (
            <div key={faq.q}>
              <h3>{faq.q}</h3>
              <p>{faq.a}</p>
            </div>
          ))}
          <p>
            <a href="/demo">Book a demo</a> · <a href="/signup">Start free</a> ·{" "}
            <a href="/privacy">Privacy</a> · <a href="/terms">Terms</a> · <a href="/security">Security</a>
          </p>
        </main>
      </noscript>
    </>
  );
}
