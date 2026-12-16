"use client";

// Layout wrappers for the marketing site.
//
// These used to fade every section in on scroll (`whileInView`), which made the
// whole page animate as you down-scrolled. Sections now render statically: the
// only entrance is the hero's own on-load entrance, and the page's motion comes
// from pointer feedback (hover lift, press) rather than scroll reveals.
import type { ReactNode } from "react";
import { cn } from "@/shared/utils/cn";

export function Reveal({
  children,
  className,
}: {
  children: ReactNode;
  className?: string;
  /** Kept for call-site compatibility; no longer used. */
  delay?: number;
  /** Kept for call-site compatibility; no longer used. */
  y?: number;
}) {
  return <div className={className}>{children}</div>;
}

export function SectionHeading({
  eyebrow,
  title,
  description,
  align = "center",
  className,
  id,
}: {
  eyebrow: string;
  title: string;
  description?: string;
  align?: "center" | "left";
  className?: string;
  id?: string;
}) {
  return (
    <Reveal
      className={cn("max-w-2xl", align === "center" ? "mx-auto text-center" : "text-left", className)}
    >
      <p className="text-xs font-semibold uppercase tracking-[0.18em] text-emerald-700 dark:text-emerald-400">
        {eyebrow}
      </p>
      <h2 id={id} className="mt-3 text-balance text-3xl font-semibold tracking-tight sm:text-4xl">
        {title}
      </h2>
      {description && (
        <p className="mt-4 text-pretty text-base leading-relaxed text-muted-foreground">{description}</p>
      )}
    </Reveal>
  );
}
