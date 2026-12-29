"use client";

// One placed widget on the dashboard grid (Task C2): the sortable wrapper
// (dnd-kit), explicit 12-column placement, the drag handle, and the
// keyboard Move buttons. Content is supplied by DashboardGrid — in C2 that
// is a placeholder container; C3 passes real widget components via
// `renderWidget`, so this shell must stay a neutral frame: it owns
// position/size and its own controls, never widget data or pagination
// props (A3-M2 trap: server-paginated props must never leak into
// client-sorted DataWidgets — that contract lives in C3's widgets).
//
// Accessibility: Move buttons and the drag handle sit in a control cluster
// that is revealed on hover/focus-within and always visible on coarse
// (touch) pointers, where hover does not exist. Buttons carry widget-named
// aria-labels and disable at grid edges (see moveAvailability). While
// hidden the cluster is also pointer-events-none so it never intercepts
// taps/clicks aimed at widget content (fix round 1 / I3).
//
// Responsive spans (fix round 1 / I2): below `lg` every widget is forced
// to `col-span-12` (full width, auto rows); at `lg` the widget's placed
// width and column start apply via STATIC class maps below — Tailwind v4
// only generates classes it can see as literals in source, so the maps
// enumerate `lg:col-span-1..12` / `lg:col-start-1..12` /
// `lg:row-start-1..30` explicitly. Row span stays an inline
// `grid-row-end: span h` longhand (unbounded h), which composes with the
// lg row-start longhand at any viewport. On coarse pointers the always-
// visible cluster would overlay content, so editable widget content gets
// top padding under coarse pointers to reserve the controls' strip.
//
// Overflow note (fix round 1 / I3): the shell keeps `overflow-hidden` for
// rounded-corner clipping. Descendant popovers/menus inside a widget are
// therefore clipped to the widget box — shadcn/Radix overlays (Dialog,
// DropdownMenu, Popover, Tooltip) portal to <body> and are unaffected;
// C3 widgets must portal (or avoid) any non-portalled absolute overlay.

import type { CSSProperties, ReactNode } from "react";
import { useSortable } from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import {
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  GripVertical,
} from "lucide-react";

import { EmbeddedSurfaceContext } from "@/components/shared/card-context";
import { Button } from "@/components/ui/button";
import { cn } from "@/shared/utils/cn";
import type { PlacedWidget } from "@/lib/widgets/types";

import type {
  WidgetMoveAvailability,
  WidgetMoveDirection,
} from "./layout-persistence";

export interface WidgetPlacementProps {
  placed: PlacedWidget;
  /** Accessible name for the container and its Move buttons. */
  title: string;
  editable: boolean;
  canMove: WidgetMoveAvailability;
  onMove?: (dir: WidgetMoveDirection) => void;
  /** "bare" drops the placement card so the widget draws its own card. */
  chrome?: "card" | "bare";
  children: ReactNode;
}

const GRID_COLUMNS = 12;

/**
 * Static responsive class maps (fix round 1 / I2). Tailwind v4 scans
 * source for literal class names — dynamically interpolated class names
 * would never be generated — so every needed literal is enumerated here.
 * Row-start is capped at 30 (far beyond C4's example layouts); placements
 * below that keep their exact data coordinates, only the lg visual start
 * clamps.
 */
const LG_COL_SPAN: Record<number, string> = {
  1: "lg:col-span-1",
  2: "lg:col-span-2",
  3: "lg:col-span-3",
  4: "lg:col-span-4",
  5: "lg:col-span-5",
  6: "lg:col-span-6",
  7: "lg:col-span-7",
  8: "lg:col-span-8",
  9: "lg:col-span-9",
  10: "lg:col-span-10",
  11: "lg:col-span-11",
  12: "lg:col-span-12",
};

const LG_COL_START: Record<number, string> = {
  1: "lg:col-start-1",
  2: "lg:col-start-2",
  3: "lg:col-start-3",
  4: "lg:col-start-4",
  5: "lg:col-start-5",
  6: "lg:col-start-6",
  7: "lg:col-start-7",
  8: "lg:col-start-8",
  9: "lg:col-start-9",
  10: "lg:col-start-10",
  11: "lg:col-start-11",
  12: "lg:col-start-12",
};

const LG_ROW_START: Record<number, string> = {
  1: "lg:row-start-1",
  2: "lg:row-start-2",
  3: "lg:row-start-3",
  4: "lg:row-start-4",
  5: "lg:row-start-5",
  6: "lg:row-start-6",
  7: "lg:row-start-7",
  8: "lg:row-start-8",
  9: "lg:row-start-9",
  10: "lg:row-start-10",
  11: "lg:row-start-11",
  12: "lg:row-start-12",
  13: "lg:row-start-13",
  14: "lg:row-start-14",
  15: "lg:row-start-15",
  16: "lg:row-start-16",
  17: "lg:row-start-17",
  18: "lg:row-start-18",
  19: "lg:row-start-19",
  20: "lg:row-start-20",
  21: "lg:row-start-21",
  22: "lg:row-start-22",
  23: "lg:row-start-23",
  24: "lg:row-start-24",
  25: "lg:row-start-25",
  26: "lg:row-start-26",
  27: "lg:row-start-27",
  28: "lg:row-start-28",
  29: "lg:row-start-29",
  30: "lg:row-start-30",
};

/** Largest 1-based row line covered by LG_ROW_START. */
const MAX_LG_ROW_START = 30;

interface PlacementLayout {
  className: string;
  style: CSSProperties;
}

/**
 * Responsive placement for one widget: base `col-span-12`, at `lg` the
 * placed width/column-start/row-start from the static maps, and the row
 * span as an inline `grid-row-end` longhand at every breakpoint. Clamped
 * defensively so a corrupt placement cannot blow out the 12-column grid;
 * valid layouts (sanitized on load) pass through unchanged.
 */
function placementLayout(placed: PlacedWidget): PlacementLayout {
  const x = Math.min(GRID_COLUMNS - 1, Math.max(0, Math.trunc(placed.x) || 0));
  const w = Math.min(
    GRID_COLUMNS - x,
    Math.max(1, Math.trunc(placed.w) || 1),
  );
  const y = Math.max(0, Math.trunc(placed.y) || 0);
  const h = Math.max(1, Math.trunc(placed.h) || 1);
  const rawRowStart = y + 1;
  const rowStart = Math.min(rawRowStart, MAX_LG_ROW_START);
  const mdSpan = w <= 6 ? "md:col-span-6" : "md:col-span-12";
  const style: CSSProperties =
    rawRowStart > MAX_LG_ROW_START
      ? { gridRowStart: rawRowStart, gridRowEnd: `span ${h}` }
      : { gridRowEnd: `span ${h}` };
  return {
    className: [
      "col-span-12",
      mdSpan,
      LG_COL_SPAN[w],
      LG_COL_START[x + 1],
      LG_ROW_START[rowStart],
    ].join(" "),
    style,
  };
}

interface ShellProps extends WidgetPlacementProps {
  nodeRef?: (element: HTMLElement | null) => void;
  sortableStyle?: CSSProperties;
  dragHandleProps?: React.ComponentProps<typeof Button>;
  isDragging?: boolean;
}

function PlacementShell({
  placed,
  title,
  editable,
  canMove,
  onMove,
  chrome = "card",
  children,
  nodeRef,
  sortableStyle,
  dragHandleProps,
  isDragging = false,
}: ShellProps) {
  const bare = chrome === "bare";
  const moveButton = (
    dir: WidgetMoveDirection,
    label: string,
    icon: ReactNode,
  ) => (
    <Button
      type="button"
      variant="ghost"
      size="icon"
      data-compact=""
      className="size-7 [@media(pointer:coarse)]:size-11"
      aria-label={`Move ${title} ${label}`}
      disabled={!canMove[dir]}
      onClick={() => onMove?.(dir)}
    >
      {icon}
    </Button>
  );

  const layout = placementLayout(placed);

  return (
    <section
      ref={nodeRef}
      data-testid={`widget-${placed.widgetId}`}
      data-widget-id={placed.widgetId}
      aria-label={title}
      style={{ ...layout.style, ...sortableStyle }}
      className={cn(
        "group relative flex min-w-0 flex-col overflow-x-hidden rounded-xl",
        !bare && "border border-border/80 bg-card text-card-foreground shadow-card transition-[border-color,box-shadow] duration-(--motion-duration-standard)",
        layout.className,
        isDragging && "z-10 opacity-90 shadow-pop ring-2 ring-primary/20",
      )}
    >
      {editable && (
        <div
          className={cn(
            // Centered at the top edge so header Export/action slots at
            // top-right stay clear on hover/focus; hidden cluster stays
            // pointer-events-none until revealed.
            "pointer-events-none absolute top-2 left-1/2 z-10 flex -translate-x-1/2 items-center gap-0.5 rounded-md border border-border bg-popover/95 p-0.5 opacity-0 shadow-pop backdrop-blur-xs transition-opacity",
            "group-hover:pointer-events-auto group-hover:opacity-100",
            "group-focus-within:pointer-events-auto group-focus-within:opacity-100",
            "focus-within:pointer-events-auto focus-within:opacity-100",
            "[@media(pointer:coarse)]:pointer-events-auto [@media(pointer:coarse)]:opacity-100",
          )}
        >
          {moveButton("up", "up", <ChevronUp aria-hidden="true" />)}
          {moveButton("down", "down", <ChevronDown aria-hidden="true" />)}
          {moveButton("left", "left", <ChevronLeft aria-hidden="true" />)}
          {moveButton("right", "right", <ChevronRight aria-hidden="true" />)}
          <Button
            type="button"
            variant="ghost"
            size="icon"
            data-compact=""
            className="size-7 touch-none cursor-grab active:cursor-grabbing [@media(pointer:coarse)]:size-11"
            aria-label={`Reorder ${title}`}
            {...dragHandleProps}
          >
            <GripVertical aria-hidden="true" />
          </Button>
        </div>
      )}
      <div
        className={cn(
          "min-h-0 flex-1",
          // On coarse pointers the control cluster is always visible, so
          // reserve its strip at the top instead of covering content
          // (fix round 1 / I2+I3). Fine pointers reveal controls only
          // transiently on hover/focus and need no reserved space.
          editable && "[@media(pointer:coarse)]:pt-14",
        )}
      >
        <EmbeddedSurfaceContext.Provider value={!bare}>
          {children}
        </EmbeddedSurfaceContext.Provider>
      </div>
    </section>
  );
}

/** Sortable variant: registers this placement as a dnd-kit sortable item. */
function SortablePlacement(props: WidgetPlacementProps) {
  const {
    attributes,
    listeners,
    setNodeRef,
    transform,
    transition,
    isDragging,
  } = useSortable({ id: props.placed.widgetId });

  return (
    <PlacementShell
      {...props}
      nodeRef={setNodeRef}
      isDragging={isDragging}
      sortableStyle={{
        transform: CSS.Translate.toString(transform),
        transition,
      }}
      dragHandleProps={{ ...attributes, ...listeners }}
    />
  );
}

/**
 * Render one placed widget. When `editable`, the shell is a dnd-kit
 * sortable item (drag via its handle — listeners live on the handle only,
 * so controls/links inside the widget stay clickable); otherwise it is a
 * static, explicitly placed container.
 */
export function WidgetPlacement(props: WidgetPlacementProps) {
  if (!props.editable) {
    return <PlacementShell {...props} />;
  }
  return <SortablePlacement {...props} />;
}
