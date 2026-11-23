import { Reveal } from "@/components/hrms/primitives"
import { SectionHeading } from "./section-heading"
import { BENEFITS } from "./data-content"

export function WhyWorkZen() {
  return (
    <section aria-label="Why WorkZen" className="border-y border-stone-100 bg-stone-50/60 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          eyebrow="Why WorkZen"
          title="Built on the choices that matter"
          description="Four decisions we made in how WorkZen is engineered — and what they mean for your team."
        />

        <div className="mt-10 grid gap-10 sm:grid-cols-2 md:gap-8">
          {BENEFITS.map((benefit, i) => (
            <Reveal key={benefit.title} delayMs={i * 60}>
              <div className="h-full border-t border-stone-200 pt-6">
                <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                  <benefit.icon className="h-5 w-5" />
                </div>
                <h3 className="mt-4 text-base font-semibold tracking-tight text-stone-900">{benefit.title}</h3>
                {benefit.lines.map((line) => (
                  <p key={line} className="mt-2 text-sm leading-relaxed text-stone-600">
                    {line}
                  </p>
                ))}
              </div>
            </Reveal>
          ))}
        </div>
      </div>
    </section>
  )
}
