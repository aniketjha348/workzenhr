import { ArrowRight, Mail, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from "@/components/ui/accordion"
import { Reveal } from "@/components/hrms/primitives"
import { FAQS } from "@/lib/marketing-content"
import { SectionHeading } from "./section-heading"

export function FaqSection({ openDemo }: { openDemo?: () => void } = {}) {
  return (
    <section id="faq" aria-labelledby="faq-heading" className="scroll-mt-20 border-t border-stone-100 bg-stone-50/60 py-14 sm:py-16">
      <div className="mx-auto max-w-3xl px-4 sm:px-6">
        <SectionHeading
          id="faq-heading"
          align="center"
          eyebrow="FAQ"
          title="Straight answers before you sign up"
          description="Attendance, payroll and setup questions, answered plainly."
        />

        <Reveal className="mt-10">
          <Accordion type="single" collapsible defaultValue="faq-0" className="bento-card w-full px-5 sm:px-6">
            {FAQS.map((faq, i) => (
              <AccordionItem key={faq.q} value={`faq-${i}`} className="border-stone-100 last:border-none">
                <AccordionTrigger className="py-4 text-left text-sm font-semibold text-stone-900 hover:no-underline">
                  {faq.q}
                </AccordionTrigger>
                <AccordionContent className="text-sm leading-relaxed text-stone-600">
                  {faq.a}
                </AccordionContent>
              </AccordionItem>
            ))}
          </Accordion>
        </Reveal>

        <div className="mt-8 flex flex-col items-center justify-between gap-4 rounded-xl border border-stone-200 bg-white p-5 sm:flex-row">
          <div>
            <p className="text-sm font-semibold text-stone-900">Still have a question?</p>
            <p className="mt-0.5 text-xs text-stone-500">
              Talk to our HR &amp; payroll team — we reply within one business day.
            </p>
          </div>
          <div className="flex shrink-0 items-center gap-2.5">
            <a
              href="mailto:support@workzenhr.in"
              className="inline-flex h-9 items-center gap-1.5 rounded-md border border-stone-300 bg-white px-3.5 text-xs font-medium text-stone-700 hover:bg-stone-50"
            >
              <Mail className="h-3.5 w-3.5 text-stone-500" />
              Email support
            </a>
            {openDemo && (
              <Button type="button" size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={openDemo}>
                <Video className="mr-1.5 h-3.5 w-3.5" />
                Book a demo <ArrowRight className="ml-1 h-3.5 w-3.5" />
              </Button>
            )}
          </div>
        </div>
      </div>
    </section>
  )
}
