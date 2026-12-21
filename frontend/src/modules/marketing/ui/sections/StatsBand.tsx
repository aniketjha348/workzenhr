"use client";

// Product facts band — the ERP stats band pattern carried by verifiable
// product facts only (no invented customer counts or uptime claims).
import { Reveal } from "../Reveal";

const STATS = [
  { value: "8", label: "Integrated HR modules on one employee record" },
  { value: "10", label: "Employees included on the free plan" },
  { value: "4", label: "Statutory deductions: PF, ESI, PT and TDS" },
  { value: "1", label: "Workspace for HR, managers and employees" },
] as const;

export function StatsBand() {
  return (
    <section aria-labelledby="stats-heading" className="py-6 sm:py-8">
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <div className="relative overflow-hidden rounded-3xl bg-gradient-mixed px-6 py-10 sm:px-10 sm:py-12">
          <h2 id="stats-heading" className="sr-only">
            WorkZen HR at a glance
          </h2>
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-0 opacity-10"
            style={{
              backgroundImage: "radial-gradient(circle, rgba(255,255,255,0.35) 1px, transparent 1px)",
              backgroundSize: "28px 28px",
            }}
          />
          <dl className="relative grid grid-cols-2 gap-8 lg:grid-cols-4 lg:gap-12">
            {STATS.map((stat) => (
              <Reveal key={stat.label}>
                <div className="flex flex-col-reverse text-center">
                  <dt className="mt-2 text-sm text-white/90">{stat.label}</dt>
                  <dd className="text-4xl font-bold tracking-tight text-white sm:text-5xl">
                    {stat.value}
                  </dd>
                </div>
              </Reveal>
            ))}
          </dl>
        </div>
      </div>
    </section>
  );
}
