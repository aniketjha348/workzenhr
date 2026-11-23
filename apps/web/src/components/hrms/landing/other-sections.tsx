import { Check } from "lucide-react"
import { Reveal } from "@/components/hrms/primitives"
import { SectionHeading } from "./section-heading"
import { INDUSTRIES, INTEGRATIONS } from "./data-content"

export function IndustriesSection() {
  return (
    <section id="industries" aria-labelledby="industries-heading" className="scroll-mt-20 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="industries-heading"
          eyebrow="Industries"
          title="Shaped for your kind of work"
          description="One platform, configured for how your industry actually runs."
        />

        <div className="mt-10 grid gap-5 sm:grid-cols-2">
          {INDUSTRIES.map((ind, i) => (
            <Reveal key={ind.key} delayMs={i * 50} className="h-full">
              <article className="h-full rounded-lg border border-stone-200 bg-white p-7 transition-colors hover:border-emerald-300">
                <div className="flex items-center gap-3.5">
                  <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                    <ind.icon className="h-5 w-5" />
                  </span>
                  <div>
                    <p className="text-xs font-semibold uppercase tracking-wider text-stone-400">{ind.label}</p>
                    <h3 className="text-base font-semibold tracking-tight text-stone-900">{ind.headline}</h3>
                  </div>
                </div>
                <p className="mt-4 text-sm leading-relaxed text-stone-600">{ind.desc}</p>
                <ul className="mt-4 space-y-2 border-t border-stone-100 pt-4">
                  {ind.bullets.map((b) => (
                    <li key={b} className="flex items-start gap-2.5 text-sm text-stone-700">
                      <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" aria-hidden="true" />
                      <span>{b}</span>
                    </li>
                  ))}
                </ul>
              </article>
            </Reveal>
          ))}
        </div>
      </div>
    </section>
  )
}

export function IntegrationsSection() {
  return (
    <section id="integrations" aria-labelledby="integrations-heading" className="scroll-mt-20 border-y border-stone-100 bg-stone-50/60 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="integrations-heading"
          eyebrow="Integrations"
          title="Plays well with your stack"
          description="From biometric devices on the shop floor to webhooks in your own systems — WorkZen connects where your company already works."
        />

        <div className="mt-9 grid grid-cols-2 gap-3.5 sm:grid-cols-3 lg:grid-cols-4">
          {INTEGRATIONS.map((intg, i) => (
            <Reveal key={intg.name} delayMs={i * 30} className="h-full">
              <div className="flex h-full items-center gap-3.5 rounded-lg border border-stone-200 bg-white p-4 transition-colors hover:border-emerald-300">
                <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                  <intg.icon className="h-5 w-5" />
                </span>
                <div className="min-w-0">
                  <p className="truncate text-sm font-semibold text-stone-900">{intg.name}</p>
                  <p className="truncate text-xs text-stone-500">{intg.note}</p>
                </div>
              </div>
            </Reveal>
          ))}
        </div>
      </div>
    </section>
  )
}
