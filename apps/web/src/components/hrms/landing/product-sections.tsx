import { BadgeCheck, Check, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Reveal } from "@/components/hrms/primitives"
import { cn } from "@/lib/utils"
import { ATTENDANCE_ROWS, CHECKINS, COMMAND_CENTER_POINTS } from "./data-content"

export function FullProductSection({ openDemo }: { openDemo: () => void }) {
  return (
    <section id="product" aria-labelledby="product-heading" className="scroll-mt-20 border-y border-stone-100 bg-stone-50/60 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="grid items-center gap-12 lg:grid-cols-2 lg:gap-16">
          {/* Left Column Description */}
          <Reveal>
            <p className="text-xs font-semibold uppercase tracking-[0.18em] text-emerald-700">
              Command Center
            </p>
            <h2 id="product-heading" className="mt-3 text-balance text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">
              A command center for your entire organization
            </h2>
            <p className="mt-4 text-pretty text-base leading-relaxed text-stone-600">
              WorkZen&apos;s dashboard turns scattered spreadsheets into one live view of your
              organization — with filters, exports and approvals living right where the data lives.
            </p>
            <div className="mt-6">
              <Button asChild variant="outline" className="border-stone-300 text-stone-700 hover:bg-stone-50">
                <button type="button" onClick={openDemo}><Video className="mr-2 h-4 w-4 text-emerald-700" />Book a live demo</button>
              </Button>
            </div>
            <ul className="mt-8 space-y-4">
              {COMMAND_CENTER_POINTS.map((pt) => (
                <li key={pt.title} className="flex gap-3.5">
                  <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20">
                    <Check className="h-3.5 w-3.5" aria-hidden="true" />
                  </span>
                  <div>
                    <p className="text-sm font-semibold text-stone-900">{pt.title}</p>
                    <p className="text-sm text-stone-600 leading-relaxed">{pt.detail}</p>
                  </div>
                </li>
              ))}
            </ul>
          </Reveal>

          {/* Right Column Product Card */}
          <Reveal delayMs={80} className="relative space-y-5">
            <div aria-hidden="true" className="pointer-events-none absolute -inset-4 rounded-3xl bg-gradient-to-tr from-emerald-300/35 via-emerald-400/30 to-teal-300/35 blur-2xl opacity-80" />
            <div className="relative rounded-2xl border border-stone-200/90 bg-white p-6 shadow-xl shadow-emerald-950/5 ring-1 ring-emerald-500/10">
              <div className="flex items-center justify-between border-b border-stone-100 pb-4">
                <div>
                  <p className="text-base font-semibold text-stone-900">Attendance Today</p>
                  <p className="text-xs text-stone-500">Illustrative dashboard preview</p>
                </div>
                <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-1 text-xs font-medium text-emerald-700 ring-1 ring-emerald-600/20">
                  43 of 47 present
                </span>
              </div>

              {/* Hourly Checkin Bars */}
              <div className="mt-5">
                <p className="text-xs font-semibold text-stone-700">Check-in distribution (Morning Peak)</p>
                <div className="mt-3 flex h-24 items-end gap-2 border-b border-stone-100 pb-2">
                  {CHECKINS.map((c) => (
                    <div key={c.time} className="flex flex-1 flex-col items-center gap-1.5">
                      <div
                        role="img"
                        aria-label={`${c.time} check-ins${c.late ? " (late peak)" : ""}`}
                        className={cn(
                          "w-full rounded-t-sm transition-all",
                          c.late ? "bg-amber-400" : "bg-emerald-600/80"
                        )}
                        style={{ height: c.height }}
                      />
                      <span className="text-[10px] text-stone-400">{c.time}</span>
                    </div>
                  ))}
                </div>
              </div>

              {/* Team Members List */}
              <div className="mt-5 space-y-2.5">
                {ATTENDANCE_ROWS.map((row) => (
                  <div key={row.name} className="flex items-center justify-between rounded-xl border border-stone-100 bg-stone-50/50 p-2.5">
                    <div className="flex items-center gap-3">
                      <span className={cn("flex h-8 w-8 items-center justify-center rounded-full text-xs font-semibold", row.tint)}>
                        {row.initials}
                      </span>
                      <div>
                        <p className="text-sm font-semibold text-stone-900 leading-tight">{row.name}</p>
                        <p className="text-xs text-stone-500">{row.team} · {row.meta}</p>
                      </div>
                    </div>
                    <span className={cn("rounded-full border px-2.5 py-0.5 text-xs font-medium", row.statusBadge)}>
                      {row.status}
                    </span>
                  </div>
                ))}
              </div>
            </div>

            {/* Floating detail badge card for depth */}
            <div
              aria-hidden="true"
              className="absolute -bottom-6 -right-2 hidden items-center gap-3 rounded-lg border border-stone-200 bg-white px-4 py-3 sm:flex lg:-right-6"
            >
              <span className="flex h-8 w-8 items-center justify-center rounded-full bg-emerald-100 text-emerald-700">
                <BadgeCheck className="h-4 w-4" />
              </span>
              <div>
                <p className="text-xs font-semibold text-stone-900">Payroll cycle</p>
                <p className="text-[11px] text-stone-500">Illustrative approval summary</p>
              </div>
            </div>
          </Reveal>
        </div>
      </div>
    </section>
  )
}
