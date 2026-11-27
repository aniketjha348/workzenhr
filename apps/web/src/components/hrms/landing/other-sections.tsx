import { Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { SectionHeading } from "./section-heading"
import { INTEGRATIONS } from "./data-content"

export function IntegrationsSection({ openDemo }: { openDemo?: () => void } = {}) {
  return (
    <section id="integrations" aria-labelledby="integrations-heading" className="scroll-mt-36 border-t border-stone-200 bg-white py-16 sm:py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="flex flex-col gap-6 sm:flex-row sm:items-end sm:justify-between">
          <SectionHeading
            id="integrations-heading"
            title="Built to fit your existing workflow"
            description="Import spreadsheets, capture mobile check-ins, handle billing, or connect external tools through the API."
          />
          {openDemo && (
            <Button variant="outline" className="w-fit shrink-0 border-stone-300 text-stone-700 hover:bg-stone-50" onClick={openDemo}>
              <Video className="mr-2 h-4 w-4 text-emerald-800" />
              Book a walkthrough
            </Button>
          )}
        </div>

        <div className="mt-10 grid gap-8 sm:grid-cols-2 lg:grid-cols-4">
          {INTEGRATIONS.map((intg, i) => (
            <Reveal key={intg.name} delayMs={i * 30} className="h-full">
              <div className="bento-card flex h-full flex-col p-5">
                <intg.icon className="h-5 w-5 text-emerald-800" />
                <p className="mt-3 text-sm font-semibold text-stone-900">{intg.name}</p>
                <p className="mt-1 text-xs leading-relaxed text-stone-600">{intg.note}</p>
              </div>
            </Reveal>
          ))}
        </div>
      </div>
    </section>
  )
}

