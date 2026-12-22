"use client";

import { ArrowRight, Scale } from "lucide-react";
import { COMPARISONS } from "@/modules/marketing/content/comparisons";
import { Reveal, SectionHeading } from "../Reveal";

export function CompareStrip() {
  return (
    <section
      id="compare"
      aria-labelledby="compare-heading"
      className="border-y border-border/60 bg-muted/30 py-16 sm:py-20"
    >
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <Reveal>
          <SectionHeading
            id="compare-heading"
            eyebrow="Compare"
            title="Switching from another HRMS?"
            description="See honest side-by-side comparisons on pricing, Indian statutory payroll (PF, ESI, PT, TDS), biometric hardware sync, Hindi ESS, ID cards, and security."
          />
        </Reveal>

        <div className="mt-10 grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          {COMPARISONS.map((c) => (
            <a
              key={c.slug}
              href={`/compare/${c.slug}`}
              className="group flex flex-col justify-between rounded-xl border border-border bg-card p-4 shadow-xs transition-all hover:-translate-y-0.5 hover:border-primary/40 hover:shadow-md"
            >
              <div>
                <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-primary/10 text-primary-strong">
                  <Scale className="h-4 w-4" aria-hidden="true" />
                </div>
                <p className="mt-3 text-sm font-semibold text-foreground">vs {c.shortName}</p>
                <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{c.competitor}</p>
              </div>
              <span className="mt-4 inline-flex items-center gap-1 text-xs font-medium text-primary-strong">
                Compare <ArrowRight className="h-3.5 w-3.5 transition-transform group-hover:translate-x-0.5" aria-hidden="true" />
              </span>
            </a>
          ))}
        </div>

        <div className="mt-6 text-center">
          <a
            href="/compare"
            className="inline-flex items-center gap-1.5 text-sm font-medium text-primary-strong underline-offset-4 hover:underline"
          >
            View full side-by-side matrix
            <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </a>
        </div>
      </div>
    </section>
  );
}
