"use client";

// Capability band. The band this replaces showed six fictional company
// wordmarks under "HR teams across India run their people ops on WorkZen" —
// social proof for customers who do not exist. What ships is a fact instead:
// the statutory and operational surface the product actually covers.
import { CheckCircle2 } from "lucide-react";

const CAPABILITIES = [
  "PF & ESI",
  "Professional tax",
  "TDS & Form 16",
  "Gratuity",
  "Shifts & attendance",
  "Leave policy",
  "Payroll runs",
  "Employee records",
] as const;

export function TrustedBy() {
  return (
    <div className="border-y bg-muted/30 py-14 sm:py-16">
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <p className="text-center text-xs font-medium uppercase tracking-[0.18em] text-muted-foreground">
          What WorkZen covers today, for teams of 10 to 5,000
        </p>
        <ul className="mt-8 flex flex-wrap items-center justify-center gap-3">
          {CAPABILITIES.map((item) => (
            <li
              key={item}
              className="inline-flex items-center gap-2 rounded-full border border-border bg-card px-3.5 py-1.5 text-sm font-medium text-foreground shadow-xs"
            >
              <CheckCircle2 aria-hidden="true" className="h-4 w-4 shrink-0 text-success" />
              {item}
            </li>
          ))}
        </ul>
      </div>
    </div>
  );
}
