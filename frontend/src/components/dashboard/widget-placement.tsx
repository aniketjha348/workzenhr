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
// aria-labels and disable at grid edges (see moveAvailability).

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
  children: ReactNode;
}

const GRID_COLUMNS = 12;

function placementStyle(placed: PlacedWidget): CSSProperties {
  // Clamp defensively: a hand-edited/corrupt placement must not blow out
  // the 12-column grid. Valid layouts (sanitized on load) pass through.
  const x = Math.min(GRID_COLUMNS - 1, Math.max(0, Math.trunc(placed.x) || 0));
  const w = Math.min(
    GRID_COLUMNS - x,
    Math.max(1, Math.trunc(placed.w) || 1),
  );
  const y = Math.max(0, Math.trunc(placed.y) || 0);
  const h = Math.max(1, Math.trunc(placed.h) || 1);
  return {
    gridColumn: `${x + 1} / span ${w}`,
    gridRow: `${y + 1} / span ${h}`,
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
  children,
  nodeRef,
  sortableStyle,
  dragHandleProps,
  isDragging = false,
}: ShellProps) {
  const moveButton = (
    dir: WidgetMoveDirection,
    label: string,
    icon: ReactNode,
  ) => (
    <Button
      type="button"
      variant="outline"
      size="icon"
      className="bg-card"
      aria-label={`Move ${title} ${label}`}
      disabled={!canMove[dir]}
      onClick={() => onMove?.(dir)}
    >
      {icon}
    </Button>
  );

  return (
    <section
      ref={nodeRef}
      data-testid={`widget-${placed.widgetId}`}
      data-widget-id={placed.widgetId}
      aria-label={title}
      style={{ ...placementStyle(placed), ...sortableStyle }}
      className={cn(
        "group relative min-w-0 overflow-hidden rounded-lg border border-border bg-card text-card-foreground shadow-card",
        isDragging && "z-10 opacity-90",
      )}
    >
      {editable && (
        <div
          className={cn(
            "absolute top-2 right-2 z-10 flex gap-1 opacity-0 transition-opacity",
            "group-hover:opacity-100 group-focus-within:opacity-100",
            "focus-within:opacity-100",
            "[@media(pointer:coarse)]:opacity-100",
          )}
        >
          {moveButton("up", "up", <ChevronUp aria-hidden="true" />)}
          {moveButton("down", "down", <ChevronDown aria-hidden="true" />)}
          {moveButton("left", "left", <ChevronLeft aria-hidden="true" />)}
          {moveButton("right", "right", <ChevronRight aria-hidden="true" />)}
          <Button
            type="button"
            variant="outline"
            size="icon"
            className="cursor-grab bg-card active:cursor-grabbing"
            aria-label={`Reorder ${title}`}
            {...dragHandleProps}
          >
            <GripVertical aria-hidden="true" />
          </Button>
        </div>
      )}
      <div className="h-full min-h-0">{children}</div>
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
