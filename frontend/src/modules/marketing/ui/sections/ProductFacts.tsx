import { PRODUCT_DEFINITION_FACTS } from "@/modules/marketing/brand-entity";
import { Reveal } from "../Reveal";

// Product facts band (AEO): a visible, quotable fact sheet under the hero.
// Server-renderable (no client hooks) so it is in the initial HTML for
// crawlers and answer engines, and reads as a normal section for users.

export function ProductFacts() {
  return (
    <section id="about-workzen" aria-labelledby="about-workzen-heading" className="scroll-mt-20 py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <Reveal>
          <div className="max-w-3xl">
            <p className="text-xs font-semibold uppercase tracking-[0.18em] text-primary-strong">
              About the product
            </p>
            <h2
              id="about-workzen-heading"
              className="mt-3 text-balance text-2xl font-semibold tracking-tight sm:text-3xl"
            >
              WorkZen HR at a glance
            </h2>
            <p className="mt-4 text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg">
              WorkZen HR is the official HRMS and payroll software at{" "}
              <strong className="font-semibold text-foreground">workzenhr.in</strong>, built
              for Indian companies. Employee records, attendance, leave, Indian payroll,
              recruitment, performance and documents live on one employee record.
            </p>
          </div>
        </Reveal>

        <Reveal delay={0.05}>
          <dl className="mt-10 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {PRODUCT_DEFINITION_FACTS.map((fact) => (
              <div
                key={fact.label}
                className="rounded-lg border border-border bg-card p-4 shadow-xs transition-[border-color,box-shadow,transform] duration-(--motion-duration-fast) ease-(--motion-ease-standard) hover:-translate-y-0.5 hover:border-primary/35 hover:shadow-md"
              >
                <dt className="text-2xs font-semibold uppercase tracking-[0.08em] text-muted-foreground">
                  {fact.label}
                </dt>
                <dd className="mt-1.5 text-sm font-medium leading-relaxed text-foreground">
                  {fact.value}
                </dd>
              </div>
            ))}
          </dl>
        </Reveal>
      </div>
    </section>
  );
}