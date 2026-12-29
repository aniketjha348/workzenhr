"use client";

// Shared workspace tabs. These are URL-backed section tabs, distinct from
// Radix Tabs used for local in-page tab groups. When a page exposes a tabpanel,
// it must link the selected tab to a real, labelled panel (and never point
// aria-controls at a panel that is not mounted).
import { useId, useRef, type ReactNode } from "react";
import { cn } from "@/shared/utils/cn";
import {
  TAB_BAR_CLASS,
  TAB_TRIGGER_ACTIVE_CLASS,
  TAB_TRIGGER_BASE_CLASS,
  TAB_TRIGGER_INACTIVE_CLASS,
} from "./tab-styles";

export type SegmentedTabsPanelMode = "none" | "active" | "all";

export function SegmentedTabs({
  tabs,
  active,
  onChange,
  idPrefix,
  panelMode = "none",
  "aria-label": ariaLabel,
}: {
  tabs: { key: string; label: string }[];
  active: string;
  onChange: (key: string) => void;
  /** Shared ID prefix used by the paired SegmentedTabPanel instances. */
  idPrefix?: string;
  /**
   * "active" links only the selected tab to its mounted panel.
   * "all" is for pages that keep every panel mounted (and hide inactive ones).
   * "none" is for navigation-like segmented controls without tabpanel content.
   */
  panelMode?: SegmentedTabsPanelMode;
  "aria-label": string;
}) {
  const autoId = useId();
  const resolvedIdPrefix = idPrefix ?? autoId;
  const tabRefs = useRef<Array<HTMLButtonElement | null>>([]);

  // ARIA tabs pattern: one tabbable tab (the active one), Arrow/Home/End
  // move focus with automatic activation, matching click behaviour.
  const onKeyDown = (e: React.KeyboardEvent) => {
    if (tabs.length === 0) return;
    const current = Math.max(0, tabs.findIndex((t) => t.key === active));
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
      className={TAB_BAR_CLASS}
      role="tablist"
      aria-label={ariaLabel}
      aria-orientation="horizontal"
      onKeyDown={onKeyDown}
    >
      {tabs.map((t, i) => {
        const isActive = t.key === active;
        const hasPanel =
          panelMode === "all" || (panelMode === "active" && isActive);
        return (
          <button
            key={t.key}
            id={`${resolvedIdPrefix}-tab-${t.key}`}
            ref={(el) => {
              tabRefs.current[i] = el;
            }}
            type="button"
            role="tab"
            data-no-press=""
            aria-selected={isActive}
            aria-controls={hasPanel ? `${resolvedIdPrefix}-panel-${t.key}` : undefined}
            tabIndex={isActive ? 0 : -1}
            onClick={() => onChange(t.key)}
            className={cn(
              TAB_TRIGGER_BASE_CLASS,
              isActive ? TAB_TRIGGER_ACTIVE_CLASS : TAB_TRIGGER_INACTIVE_CLASS
            )}
          >
            {t.label}
          </button>
        );
      })}
    </div>
  );
}

/**
 * Matching tabpanel for SegmentedTabs. In active mode, inactive content is
 * unmounted so expensive module queries/components remain lazy. In all mode,
 * keepMounted preserves page state while the hidden attribute removes inactive
 * panels from the accessibility tree and keyboard tab order.
 */
export function SegmentedTabPanel({
  idPrefix,
  tabKey,
  activeKey,
  keepMounted = false,
  className,
  children,
}: {
  idPrefix: string;
  tabKey: string;
  activeKey: string;
  keepMounted?: boolean;
  className?: string;
  children: ReactNode;
}) {
  const isActive = tabKey === activeKey;
  if (!isActive && !keepMounted) return null;

  return (
    <section
      id={`${idPrefix}-panel-${tabKey}`}
      role="tabpanel"
      aria-labelledby={`${idPrefix}-tab-${tabKey}`}
      tabIndex={0}
      hidden={!isActive}
      className={cn(className, !isActive && "hidden")}
    >
      {children}
    </section>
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
      className={cn("inline-flex h-9 items-center rounded-lg bg-muted p-[3px] max-sm:h-11", className)}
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
