"use client";

// FAQ — the Resources target for the navbar, rendered with a shadcn accordion.
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from "@/components/ui/accordion";
import { Link } from "@/components/layout/router.client";
import { Reveal, SectionHeading } from "../Reveal";
import { FinalCta } from "./FinalCta";

const FAQS = [
  {
    q: "How is my organization's data isolated from others?",
    a: "Every organization is a separate tenant with its own workspace, user directory and access control, reachable only at its own subdomain. Employee records, payroll inputs and documents are scoped to your tenant at the database layer — one company's admins can never query another's data, and permissions are re-checked on every request, not just at login.",
  },
  {
    q: "How do subdomains and custom domains work?",
    a: "When you sign up you choose a workspace slug — for example acme.workzenhr.example — and that isolated workspace is live within seconds. Business and Enterprise plans can point a custom domain such as hr.yourcompany.com at WorkZen, with TLS provisioned automatically.",
  },
  {
    q: "How do you keep payroll compliant with Indian statutory rules?",
    a: "Statutory components — PF, ESI, professional tax and TDS — are modeled as configurable, versioned rule sets rather than hard-coded formulas. Our team reviews every rule change against official notifications and versions it before it reaches production, so any payslip can be traced back to the exact rule set that produced it.",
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
];

export function Faq() {
  return (
    <section id="resources" aria-labelledby="faq-heading" className="scroll-mt-20 py-20 sm:py-24">
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <div id="faq" className="scroll-mt-24">
          <SectionHeading
            id="faq-heading"
            eyebrow="Resources"
            title="Frequently asked questions"
            description="The things teams usually ask before making the switch. Anything else — we are one message away."
          />

          <Reveal className="mx-auto mt-10 max-w-3xl">
            <Accordion type="single" collapsible className="rounded-xl border bg-card px-6 shadow-sm">
              {FAQS.map((faq, i) => (
                <AccordionItem key={faq.q} value={`faq-${i}`}>
                  <AccordionTrigger className="text-left text-sm font-semibold hover:no-underline">
                    {faq.q}
                  </AccordionTrigger>
                  <AccordionContent className="text-sm leading-relaxed text-muted-foreground">
                    {faq.a}
                  </AccordionContent>
                </AccordionItem>
              ))}
            </Accordion>
          </Reveal>

          <Reveal className="mt-6">
            <p className="text-center text-sm text-muted-foreground">
              Still curious?{" "}
              <Link
                to="/demo"
                className="font-medium text-emerald-700 underline-offset-4 hover:underline dark:text-emerald-400"
              >
                Book a walkthrough
              </Link>{" "}
              with our team.
            </p>
          </Reveal>
        </div>
        <FinalCta />
      </div>
    </section>
  );
}
