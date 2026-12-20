"use client";

import { Check, ShieldCheck } from "lucide-react";
import { motion, useReducedMotion } from "framer-motion";
import { LogoMark } from "@/components/shared/Logo";

const BRAND_POINTS = [
  "Multi-tenant isolation",
  "Payroll with PF, ESI, PT and TDS",
  "One system of record for people ops",
];

export function LoginBrandPanel() {
  const reduced = useReducedMotion();
  return (
    <motion.div
      initial={reduced ? false : { opacity: 0 }}
      animate={{ opacity: 1 }}
      transition={reduced ? { duration: 0 } : { duration: 0.5, ease: [0.2, 0, 0, 1] }}
      className="dark relative hidden flex-1 overflow-hidden bg-brand-panel p-12 text-brand-panel-foreground lg:flex lg:flex-col xl:p-16">
      {/* Subtle emerald glow */}
      <div className="pointer-events-none absolute -top-40 right-[-12%] h-[30rem] w-[30rem] rounded-full bg-success/20 blur-3xl" />
      <div className="pointer-events-none absolute bottom-[-18%] left-[-10%] h-[24rem] w-[24rem] rounded-full bg-success/10 blur-3xl" />
      {/* Watermark */}
      <LogoMark className="pointer-events-none absolute -bottom-24 -right-20 h-[26rem] w-[26rem] opacity-[0.05]" />

      <div className="relative flex flex-1 flex-col justify-between gap-12">
        <div className="flex items-center gap-2.5">
          <LogoMark className="h-8 w-8" />
          <span className="text-sm font-semibold tracking-tight">WorkZen HR</span>
        </div>

        <div className="max-w-md space-y-7">
          <h2 className="text-3xl font-semibold leading-tight tracking-tight xl:text-4xl">
            HR, payroll and people ops in one platform.
          </h2>
          <ul className="space-y-3.5">
            {BRAND_POINTS.map((point, i) => (
              <motion.li
                key={point}
                initial={reduced ? false : { opacity: 0, x: -12 }}
                animate={{ opacity: 1, x: 0 }}
                transition={reduced ? { duration: 0 } : { duration: 0.4, delay: 0.15 + i * 0.12, ease: [0.2, 0, 0, 1] }}
                className="flex items-center gap-3 text-sm text-brand-panel-foreground"
              >
                <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-success/15 text-success">
                  <Check className="h-3 w-3" aria-hidden="true" />
                </span>
                {point}
              </motion.li>
            ))}
          </ul>
        </div>

        <div className="flex items-center gap-2.5 border-t border-brand-panel-foreground/10 pt-5 text-xs text-brand-panel-foreground">
          <ShieldCheck className="h-4 w-4 shrink-0 text-success" aria-hidden="true" />
          <span>Role-based access · Tenant-isolated data · Full audit trail</span>
        </div>
      </div>
    </motion.div>
  );
}
