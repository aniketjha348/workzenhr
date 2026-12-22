// Shared underline tab-bar classes used by Radix Tabs (ui/tabs.tsx) and
// SegmentedTabs so both page-level tab patterns stay pixel-identical.
export const TAB_BAR_CLASS =
  "-mx-1 flex gap-1 overflow-x-auto border-b px-1 py-0.5 max-sm:pr-6 max-sm:[mask-image:linear-gradient(to_right,black_calc(100%-24px),transparent)]";

export const TAB_TRIGGER_BASE_CLASS =
  "inline-flex shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-t-md border-b-2 px-3 pb-2.5 pt-1.5 text-sm font-medium text-muted-foreground outline-none transition-[color,background-color,border-color] duration-(--motion-duration-fast) focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring/50 max-sm:min-h-11";

export const TAB_TRIGGER_INACTIVE_CLASS =
  "border-transparent hover:border-muted-foreground/30 hover:bg-accent/50 hover:text-foreground";

export const TAB_TRIGGER_ACTIVE_CLASS = "border-primary text-foreground";
