"use client";

// Final CTA band — a restrained brand panel with quiet zen arcs.
import { ArrowRight } from "lucide-react";
import { Button } from "@/components/ui/button";
import { navigate } from "@/components/layout/router.client";
import { Reveal } from "../Reveal";

export function FinalCta() {
  return (
    <div className="mt-16 sm:mt-20">
        <Reveal>
          <div className="relative overflow-hidden rounded-2xl bg-brand-panel px-6 py-16 text-center text-brand-panel-foreground sm:px-12 sm:py-20">
            {/* Quiet zen arcs, top right. */}
            <svg
              aria-hidden="true"
              className="pointer-events-none absolute -right-40 -top-48 h-[560px] w-[560px] text-brand-panel-foreground/[0.06]"
              fill="none"
            >
              {[70, 130, 190, 250].map((radius) => (
                <circle key={radius} cx="280" cy="280" r={radius} stroke="currentColor" strokeWidth="1" />
              ))}
            </svg>
            {/* Soft glow, bottom left. */}
            <div
              aria-hidden="true"
              className="pointer-events-none absolute -bottom-32 -left-24 h-72 w-72 rounded-full bg-primary/25 blur-3xl"
            />

            <h3 className="relative text-balance text-3xl font-semibold tracking-tight sm:text-4xl">
              Run HR like it's 2026.
            </h3>
            <p className="relative mx-auto mt-4 max-w-xl text-pretty text-sm leading-relaxed text-brand-panel-foreground/80 sm:text-base">
              Set up your workspace in minutes, invite your team, and let the paperwork run itself.
            </p>
            <div className="relative mt-8 flex flex-col items-center justify-center gap-3 sm:flex-row">
              <Button
                size="lg"
                className="h-11 bg-brand-panel-foreground px-6 text-brand-panel hover:bg-brand-panel-foreground/90"
                onClick={() => navigate("/signup")}
              >
                Start free
                <ArrowRight className="h-4 w-4" />
              </Button>
              <Button
                size="lg"
                variant="outline"
                className="h-11 border-white/25 bg-transparent px-6 text-white hover:bg-white/10 hover:text-white dark:border-white/25 dark:bg-transparent dark:hover:bg-white/10 dark:hover:text-white"
                onClick={() => navigate("/demo")}
              >
                Book a demo
              </Button>
            </div>
            <p className="relative mt-5 text-xs text-brand-panel-foreground/60">
              Free plan · No credit card required
            </p>
          </div>
        </Reveal>
    </div>
  );
}
