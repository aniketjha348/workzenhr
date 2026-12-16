"use client";

// Hero — centered headline, dual CTA and the hand-crafted product preview.
import { motion, type Variants } from "framer-motion";
import { ArrowRight, CalendarClock } from "lucide-react";
import { Button } from "@/components/ui/button";
import { navigate } from "@/components/layout/router.client";
import { HeroPreview } from "./HeroPreview";
import { TrustedBy } from "./TrustedBy";

const EASE: [number, number, number, number] = [0.21, 0.47, 0.32, 0.98];

const container: Variants = {
  hidden: {},
  show: { transition: { staggerChildren: 0.07, delayChildren: 0.04 } },
};

const item: Variants = {
  hidden: { opacity: 0, y: 12 },
  show: { opacity: 1, y: 0, transition: { duration: 0.4, ease: EASE } },
};

export function Hero() {
  return (
    <section className="relative overflow-hidden">
      {/* A single, very soft emerald tint keeps the top of the page airy. */}
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10">
        <div className="absolute left-1/2 top-[-220px] h-[440px] w-[840px] max-w-full -translate-x-1/2 rounded-full bg-emerald-200/30 blur-[110px] dark:bg-emerald-900/20" />
      </div>

      <div className="mx-auto max-w-6xl px-4 pb-20 pt-20 sm:px-6 sm:pb-24 sm:pt-24 lg:px-8">
        <motion.div
          variants={container}
          initial="hidden"
          animate="show"
          className="mx-auto max-w-3xl text-center"
        >
          <motion.div variants={item}>
            <span className="inline-flex items-center gap-2 rounded-full border border-emerald-200 bg-emerald-50 px-3 py-1 text-xs font-medium text-emerald-800 dark:border-emerald-900/60 dark:bg-emerald-950/60 dark:text-emerald-300">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-500" />
              Now with PF, ESI, PT and TDS payroll
            </span>
          </motion.div>

          <motion.h1
            variants={item}
            className="mt-7 text-balance text-4xl font-semibold tracking-tight sm:text-5xl lg:text-[3.5rem] lg:leading-[1.05]"
          >
            The HRMS software your whole company actually uses.
          </motion.h1>

          <motion.p
            variants={item}
            className="mx-auto mt-5 max-w-xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg"
          >
            Employee records, attendance, leave, payroll, recruitment and performance —
            one source of truth for teams across India.
          </motion.p>

          <motion.div
            variants={item}
            className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row"
          >
            <Button size="lg" className="h-11 px-6" onClick={() => navigate("/signup")}>
              Start free
              <ArrowRight className="h-4 w-4" />
            </Button>
            <Button
              size="lg"
              variant="outline"
              className="h-11 px-6"
              onClick={() => navigate("/demo")}
            >
              <CalendarClock className="h-4 w-4" />
              Book a demo
            </Button>
          </motion.div>

          <motion.p variants={item} className="mt-3 text-xs text-muted-foreground">
            Free plan available · No credit card required
          </motion.p>
        </motion.div>

        <HeroPreview />
      </div>
      <TrustedBy />
    </section>
  );
}
