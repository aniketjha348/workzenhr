import { Check, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"
import { SectionHeading } from "./section-heading"
import { LARGE_FEATURES, MEDIUM_FEATURES } from "./data-features"

export function FullFeaturesSection({ openDemo }: { openDemo: () => void }) {
  return (
    <section id="features" aria-labelledby="features-heading" className="scroll-mt-20 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <SectionHeading
          id="features-heading"
          eyebrow="Product"
          title="Core HR to payroll, in one system"
          description="Employee records, attendance, leave, payroll, recruitment and performance share one data model and one permission system."
        />
        <div className="mt-6 flex justify-center">
          <Button asChild variant="outline" className="border-stone-300 text-stone-700 hover:bg-stone-50">
            <button type="button" onClick={openDemo}><Video className="mr-2 h-4 w-4 text-emerald-700" />Book a live demo</button>
          </Button>
        </div>

        <div className="mt-10 grid gap-5 sm:grid-cols-2 lg:grid-cols-6">
          {/* Large feature cards: real screenshots only where available */}
          {LARGE_FEATURES.map((feat) => (
            <div
              key={feat.title}
              className="overflow-hidden rounded-lg border border-stone-200 bg-white transition-colors hover:border-emerald-300 lg:col-span-3"
            >
              <div className="p-7">
                <span className="flex h-11 w-11 items-center justify-center rounded-xl bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                  <feat.icon className="h-6 w-6" />
                </span>
                <h3 className="mt-5 text-lg font-semibold tracking-tight text-stone-900">{feat.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-stone-600">{feat.desc}</p>
                <ul className="mt-4 space-y-1.5">
                  {feat.bullets.map((b) => (
                    <li key={b} className="flex items-start gap-2 text-xs text-stone-600">
                      <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-700" aria-hidden="true" />
                      <span>{b}</span>
                    </li>
                  ))}
                </ul>
              </div>
              {feat.screenshot && (
                <>
                  <div className="border-t border-stone-200 bg-stone-50/70 px-4 py-2.5">
                    <p className="text-xs font-medium text-stone-700">{feat.screenshotCaption}</p>
                  </div>
                  <img
                    src={feat.screenshot}
                    alt={feat.screenshotAlt || feat.title}
                    className="block h-56 w-full object-cover object-top"
                    loading="lazy"
                  />
                </>
              )}
            </div>
          ))}

          {/* Medium feature cards: screenshot only where it genuinely helps */}
          {MEDIUM_FEATURES.map((feat) => (
            <div
              key={feat.title}
              className="overflow-hidden rounded-lg border border-stone-200 bg-white transition-colors hover:border-emerald-300 lg:col-span-2"
            >
              <div className="p-6">
                <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-stone-50 text-emerald-700 ring-1 ring-stone-200">
                  <feat.icon className="h-5 w-5" />
                </span>
                <h3 className="mt-4 text-base font-semibold tracking-tight text-stone-900">{feat.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-stone-600">{feat.desc}</p>
                <ul className="mt-4 space-y-1.5">
                  {feat.bullets.map((b) => (
                    <li key={b} className="flex items-start gap-2 text-xs text-stone-600">
                      <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-700" aria-hidden="true" />
                      <span>{b}</span>
                    </li>
                  ))}
                </ul>
              </div>
              {feat.screenshot && (
                <>
                  <div className="border-t border-stone-200 bg-stone-50/70 px-4 py-2.5">
                    <p className="text-xs font-medium text-stone-700">{feat.screenshotCaption}</p>
                  </div>
                  <img
                    src={feat.screenshot}
                    alt={feat.screenshotAlt || feat.title}
                    className={cn(
                      "block w-full object-cover object-top",
                      feat.screenshot.includes("mobile") ? "mx-auto h-64 max-w-[280px]" : "h-56"
                    )}
                    loading="lazy"
                  />
                </>
              )}
            </div>
          ))}
        </div>
      </div>
    </section>
  )
}
