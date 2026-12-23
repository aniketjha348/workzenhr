"use client";

// Hero — ERP-style split hero: copy on the left, product preview on the right,
// over a radial gradient + grid backdrop. Entrance motion is reduced-motion safe.
import { motion, type Variants } from "framer-motion";
import {
  ArrowRight,
  CalendarClock,
  CheckCircle2,
  Sparkles,
  UserCheck,
  Wallet,
} from "lucide-react";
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

const TRUST_POINTS = [
  "No credit card required",
  "Free plan for up to 10 employees",
  "Complete statutory compliance for India",
] as const;

export function Hero() {
  return (
    <section className="relative overflow-hidden">
      {/* Radial brand wash, grid pattern and slow floating orbs. */}
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10">
        <div className="absolute inset-0 bg-gradient-radial opacity-40" />
        <div
          className="absolute inset-0 opacity-[0.05]"
          style={{
            backgroundImage:
              "linear-gradient(var(--border) 1px, transparent 1px), linear-gradient(90deg, var(--border) 1px, transparent 1px)",
            backgroundSize: "60px 60px",
          }}
        />
        <div className="animate-float-slow absolute -left-40 top-20 h-[460px] w-[460px] rounded-full bg-primary/10 blur-[120px] dark:bg-primary/5" />
        <div className="animate-float absolute -right-40 bottom-10 h-[420px] w-[420px] rounded-full bg-chart-5/10 blur-[120px]" />
      </div>

      <div className="mx-auto max-w-6xl px-4 pb-16 pt-14 sm:px-6 sm:pb-20 sm:pt-20 lg:px-8 lg:pb-24">
        <div className="grid items-center gap-12 lg:grid-cols-2 lg:gap-12 xl:gap-16">
          <motion.div
            variants={container}
            initial={false}
            animate="show"
            className="text-center lg:text-left"
          >
            <motion.div variants={item}>
              <span className="inline-flex items-center gap-1.5 rounded-full border border-primary/20 bg-primary/10 px-3 py-1 text-xs font-medium text-primary-strong">
                <Sparkles className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                Now with employee ID cards, Hindi portal, and automated tax compliance
              </span>
            </motion.div>

            <motion.h1
              variants={item}
              className="mt-6 text-balance text-4xl font-bold leading-[1.08] tracking-tight sm:text-5xl lg:text-6xl"
            >
              Indian HRMS &amp; payroll software your whole company{" "}
              <span className="text-gradient">actually uses.</span>
            </motion.h1>

            {/* Self-contained fact sentence for search engines and AI answer
                engines: brand + official domain + what it is + who it is for,
                in plain text right under the H1. */}
            <motion.p
              variants={item}
              className="mx-auto mt-5 max-w-xl text-pretty text-base leading-relaxed text-muted-foreground sm:text-lg lg:mx-0"
            >
              <strong className="font-semibold text-foreground">WorkZen HR (workzenhr.in)</strong>{" "}
              is a self-serve Indian HRMS and payroll software for small and medium
              businesses: employee records, attendance, leave, PF/ESI/PT/TDS payroll,
              recruitment and performance — with a free-forever plan for up to 10
              employees and biometric device sync.
            </motion.p>

            <motion.div
              variants={item}
              className="mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row lg:justify-start"
            >
              <Button
                size="lg"
                className="h-11 w-full px-6 sm:w-auto"
                onClick={() => navigate("/signup")}
              >
                Start free
                <ArrowRight className="h-4 w-4" />
              </Button>
              <Button
                size="lg"
                variant="outline"
                className="h-11 w-full px-6 sm:w-auto"
                onClick={() => navigate("/demo")}
              >
                <CalendarClock className="h-4 w-4" />
                Book a demo
              </Button>
            </motion.div>

            <motion.ul
              variants={item}
              className="mt-10 flex flex-wrap items-center justify-center gap-x-6 gap-y-2.5 lg:justify-start"
            >
              {TRUST_POINTS.map((point) => (
                <li key={point} className="flex items-center gap-2 text-sm text-muted-foreground">
                  <CheckCircle2 className="h-5 w-5 shrink-0 text-success" aria-hidden="true" />
                  {point}
                </li>
              ))}
            </motion.ul>
          </motion.div>

          <div className="relative mx-auto w-full max-w-xl lg:max-w-none">
            <div className="lg:[transform:perspective(1400px)_rotateY(-4deg)_rotateX(1.5deg)]">
              <div className="animate-float-slow">
                <HeroPreview />
              </div>
            </div>

            {/* Floating stat cards for depth (decorative duplicates of the mock). */}
            <div
              aria-hidden="true"
              className="animate-float absolute -right-3 -top-6 hidden items-center gap-3 rounded-2xl border border-border bg-card/95 px-4 py-3 shadow-pop backdrop-blur lg:flex xl:-right-8"
            >
              <span className="flex h-10 w-10 items-center justify-center rounded-full bg-primary/10 text-primary-strong">
                <UserCheck className="h-5 w-5" />
              </span>
              <div>
                <p className="text-xs text-muted-foreground">Present today</p>
                <p className="text-sm font-bold text-foreground">19 of 24</p>
              </div>
            </div>
            <div
              aria-hidden="true"
              className="animate-float-fast absolute -bottom-5 -left-3 hidden items-center gap-3 rounded-2xl border border-border bg-card/95 px-4 py-3 shadow-pop backdrop-blur lg:flex xl:-left-8"
            >
              <span className="flex h-10 w-10 items-center justify-center rounded-full bg-primary/10 text-primary-strong">
                <Wallet className="h-5 w-5" />
              </span>
              <div>
                <p className="text-xs text-muted-foreground">Payroll</p>
                <p className="text-sm font-bold text-primary-strong">PF · ESI · TDS ready</p>
              </div>
            </div>
          </div>
        </div>
      </div>
      <TrustedBy />
    </section>
  );
}
