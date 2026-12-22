"use client";

// Benefits / Why WorkZen — three value props with hairline-top treatment.
import { Scale, ShieldCheck, Zap, type LucideIcon } from "lucide-react";
import { Reveal } from "../Reveal";

const BENEFITS: { icon: LucideIcon; title: string; lines: string[] }[] = [
  {
    icon: ShieldCheck,
    title: "Multi-tenant by design",
    lines: [
      "Every organization gets an isolated workspace at its own subdomain — separate data, separate user directory, separate access control.",
      "Your employees never share a boundary with another company's, and permissions are verified on every request, not just at login.",
    ],
  },
  {
    icon: Scale,
    title: "Traceable payroll rules",
    lines: [
      "PF, ESI, professional tax and TDS are modeled as configurable, versioned rule sets — never hard-coded formulas.",
      "Our team reviews every statutory update before it reaches production, and each payslip traces back to the exact rule set that produced it. Your company and its advisor remain responsible for reviewing final filings.",
    ],
  },
  {
    icon: Zap,
    title: "Feels like a product, not software",
    lines: [
      "A calm, minimalist interface your whole company will enjoy using — from the HR desk to the shop floor.",
      "Fast, consistent and considered across every module, on desktop and mobile.",
    ],
  },
];

export function Benefits() {
  return (
    <div id="why-workzen" className="mt-16 scroll-mt-20 border-t pt-12 sm:mt-20 sm:pt-16">
      <div className="max-w-2xl">
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-primary-strong">
          Why WorkZen
        </p>
        <h3 className="mt-3 text-balance text-2xl font-semibold tracking-tight sm:text-3xl">
          Deliberate about the things that matter
        </h3>
        <p className="mt-3 text-pretty text-sm leading-relaxed text-muted-foreground sm:text-base">
          Three choices we made in how WorkZen is built — and what they mean for your team.
        </p>
      </div>
      <div className="mt-10 grid gap-10 md:grid-cols-3 md:gap-6 lg:gap-10">
        {BENEFITS.map((benefit, i) => (
          <Reveal key={benefit.title} delay={i * 0.08}>
            <div className="h-full border-t pt-6">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-primary/10 text-primary-strong ring-1 ring-inset ring-black/[0.04] dark:ring-white/[0.06]">
                <benefit.icon className="h-5 w-5" />
              </div>
              <h4 className="mt-4 text-base font-semibold tracking-tight">{benefit.title}</h4>
              {benefit.lines.map((line) => (
                <p key={line} className="mt-2 text-sm leading-relaxed text-muted-foreground">
                  {line}
                </p>
              ))}
            </div>
          </Reveal>
        ))}
      </div>
    </div>
  );
}
