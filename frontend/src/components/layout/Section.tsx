import { useId, type ReactNode } from "react";
import { cn } from "@/shared/utils/cn";

// ---------- Section ----------
//
// Semantic page section: a <section> labelled by its own heading, with an
// optional description and a right-aligned action cluster. Replaces the
// divergent module-local `Section` helpers (employees form sections, payroll
// rule dialog) that rendered titles as <p>/<div> with no heading semantics.
//
// Heading hierarchy: PageHeader owns the page <h1>; sections default to <h2>
// and accept headingLevel 3/4 when nested under another section heading.
// The header row stacks on phones and sits side-by-side from sm, mirroring
// PageHeader. Server-safe (no client hooks beyond useId).

export function Section({
  title,
  description,
  actions,
  headingLevel = 2,
  id,
  className,
  children,
  "aria-label": ariaLabel,
  "aria-labelledby": ariaLabelledBy,
}: {
  title?: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  headingLevel?: 2 | 3 | 4;
  id?: string;
  className?: string;
  children?: ReactNode;
  "aria-label"?: string;
  "aria-labelledby"?: string;
}) {
  const uid = useId().replace(/:/g, "");
  const headingId = `${uid}-heading`;
  const descriptionId = `${uid}-description`;
  const hasHeading = title !== undefined && title !== null && title !== "";
  const labelledBy = ariaLabelledBy ?? (!ariaLabel && hasHeading ? headingId : undefined);
  const HeadingTag = (`h${headingLevel}`) as "h2" | "h3" | "h4";

  return (
    <section
      id={id}
      aria-label={ariaLabel}
      aria-labelledby={labelledBy}
      aria-describedby={description ? descriptionId : undefined}
      className={cn("space-y-3", className)}
    >
      {(hasHeading || description || actions) && (
        <div className="flex flex-col gap-2 sm:flex-row sm:items-start sm:justify-between">
          <div className="min-w-0 space-y-1">
            {hasHeading && (
              <HeadingTag id={headingId} className="text-base font-semibold tracking-tight break-words">
                {title}
              </HeadingTag>
            )}
            {description && (
              <p id={descriptionId} className="text-xs text-muted-foreground">
                {description}
              </p>
            )}
          </div>
          {actions && <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>}
        </div>
      )}
      {children}
    </section>
  );
}
