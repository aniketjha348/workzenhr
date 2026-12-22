"use client";

// WorkZen HR — shared tab / segmented navigation primitives (plan §5.8/§6:
// `tenant/growth/growth-tabs.tsx` → `components/shared/SegmentedTabs.tsx`).
// SegmentedTabs: underline-style tab bar (Recruitment / Performance / Reports / Settings).
// Segmented: compact pill control (review scope, goal scope).
import { useId, useRef } from "react";
import { cn } from "@/shared/utils/cn";

export function SegmentedTabs({
  tabs,
  active,
  onChange,
  panelIdPrefix,
  "aria-label": ariaLabel,
}: {
  tabs: { key: string; label: string }[];
  active: string;
  onChange: (key: string) => void;
  /** When set, links each tab to `${panelIdPrefix}-panel-${key}` via aria-controls. */
  panelIdPrefix?: string;
  "aria-label"?: string;
}) {
  const autoId = useId();
  const idPrefix = panelIdPrefix ?? autoId;
  const tabRefs = useRef<Array<HTMLButtonElement | null>>([]);

  // ARIA tabs pattern: one tabbable tab (the active one), Arrow/Home/End
  // move focus with automatic activation, matching click behaviour.
  const onKeyDown = (e: React.KeyboardEvent) => {
    const current = Math.max(
      0,
      tabs.findIndex((t) => t.key === active),
    );
    let next: number | null = null;
    if (e.key === "ArrowRight") next = (current + 1) % tabs.length;
    else if (e.key === "ArrowLeft") next = (current - 1 + tabs.length) % tabs.length;
    else if (e.key === "Home") next = 0;
    else if (e.key === "End") next = tabs.length - 1;
    if (next === null) return;
    e.preventDefault();
    onChange(tabs[next].key);
    tabRefs.current[next]?.focus();
  };

  return (
    <div
      className="-mx-1 flex gap-1 overflow-x-auto border-b px-1 py-0.5 max-sm:pr-6 max-sm:[mask-image:linear-gradient(to_right,black_calc(100%-24px),transparent)]"
      role="tablist"
      aria-label={ariaLabel}
      aria-orientation="horizontal"
      onKeyDown={onKeyDown}
    >
      {tabs.map((t, i) => {
        const isActive = t.key === active;
        return (
          <button
            key={t.key}
            id={`${idPrefix}-tab-${t.key}`}
            ref={(el) => {
              tabRefs.current[i] = el;
            }}
            type="button"
            role="tab"
            data-no-press=""
            aria-selected={isActive}
            aria-controls={panelIdPrefix ? `${panelIdPrefix}-panel-${t.key}` : undefined}
            tabIndex={isActive ? 0 : -1}
            onClick={() => onChange(t.key)}
            className={cn(
              "whitespace-nowrap border-b-2 px-3 pb-2.5 pt-1.5 text-sm font-medium outline-none transition-[color,background-color,border-color] duration-(--motion-duration-fast) focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-inset rounded-t-md",
              isActive
                ? "border-primary text-foreground"
                : "border-transparent text-muted-foreground hover:bg-accent/50 hover:border-muted-foreground/30 hover:text-foreground"
            )}
          >
            {t.label}
          </button>
        );
      })}
    </div>
  );
}

export function Segmented({
  options,
  value,
  onChange,
  className,
  "aria-label": ariaLabel,
  "aria-labelledby": ariaLabelledBy,
}: {
  options: { value: string; label: string }[];
  value: string;
  onChange: (value: string) => void;
  className?: string;
  "aria-label"?: string;
  "aria-labelledby"?: string;
}) {
  return (
    <div
      className={cn("inline-flex h-9 items-center rounded-lg bg-muted p-[3px]", className)}
      role="group"
      aria-label={ariaLabel}
      aria-labelledby={ariaLabelledBy}
    >
      {options.map((o) => (
        <button
          key={o.value}
          type="button"
          data-compact=""
          data-no-press=""
          aria-pressed={o.value === value}
          onClick={() => onChange(o.value)}
          className={cn(
            "h-full rounded-md border border-transparent px-3 text-sm font-medium outline-none transition-[color,background-color,box-shadow] duration-(--motion-duration-fast) focus-visible:ring-[3px] focus-visible:ring-ring/50",
            o.value === value
              ? "bg-background text-foreground shadow-xs dark:border-input dark:bg-input/30"
              : "text-muted-foreground hover:text-foreground"
          )}
        >
          {o.label}
        </button>
      ))}
    </div>
  );
}
