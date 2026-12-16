"use client";

// FAQ — the Resources target for the navbar, rendered with a shadcn accordion.
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from "@/components/ui/accordion";
import { Link } from "@/components/layout/router.client";
import { Reveal, SectionHeading } from "../Reveal";
import { MARKETING_FAQS } from "./faq-data";
import { FinalCta } from "./FinalCta";

const FAQS = MARKETING_FAQS;
export function Faq() {
  return (
    <section id="resources" aria-labelledby="faq-heading" className="scroll-mt-20 py-20 sm:py-24">
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <div id="faq" className="scroll-mt-24">
          <SectionHeading
            id="faq-heading"
            eyebrow="Resources"
            title="Frequently asked questions"
            description="The things teams usually ask before making the switch. Anything else — we are one message away."
          />

          <Reveal className="mx-auto mt-10 max-w-3xl">
            <Accordion type="single" collapsible className="rounded-xl border bg-card px-6 shadow-sm">
              {FAQS.map((faq, i) => (
                <AccordionItem key={faq.q} value={`faq-${i}`}>
                  <AccordionTrigger className="text-left text-sm font-semibold hover:no-underline">
                    {faq.q}
                  </AccordionTrigger>
                  <AccordionContent className="text-sm leading-relaxed text-muted-foreground">
                    {faq.a}
                  </AccordionContent>
                </AccordionItem>
              ))}
            </Accordion>
          </Reveal>

          <Reveal className="mt-6">
            <p className="text-center text-sm text-muted-foreground">
              Still curious?{" "}
              <Link
                to="/demo"
                className="font-medium text-emerald-700 underline-offset-4 hover:underline dark:text-emerald-400"
              >
                Book a walkthrough
              </Link>{" "}
              with our team.
            </p>
          </Reveal>
        </div>
        <FinalCta />
      </div>
    </section>
  );
}
