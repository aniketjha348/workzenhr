"use client";

// DashboardGrid (Task C2, rulings P11, A3-M2): renders C1 `PlacedWidget[]`
// as containers on a 12-column CSS grid (`repeat(12, 1fr)` via
// `grid-cols-12`, 80px auto rows). Placement is responsive (fix round 1 /
// I2, in widget-placement.tsx): below `lg` every widget spans all 12
// columns; at `lg` its placed x/y/w/h apply via static classes. Moves
// exchange geometry only among involved widgets (I1) — untouched
// placements, gaps included, survive reorders byte-identical.
//
// Reordering happens two ways, both funnelling into the pure helpers in
// layout-persistence.ts so pointer, touch and keyboard paths agree:
// - dnd-kit sortable (PointerSensor with a 250ms activation delay so touch
//   users can still scroll until they long-press; KeyboardSensor on the
//   drag handle; rect strategy for grids). Drag *simulation* is not covered
//   by happy-dom tests — the wiring is typechecked and the shared
//   `reorderWidgets` logic is unit-tested.
// - Move Up/Down/Left/Right buttons on every widget (visible on
//   hover/focus, always on coarse pointers), disabled at row/array edges.
//
// The grid is controlled: it renders `layout` and reports every change via
// `onLayoutChange`; persisting is the caller's job (`saveLayout` in
// layout-persistence.ts — localStorage only; no server sync endpoint
// exists). Resize and free-form placement are deliberately deferred (YAGNI
// per brief). C2 renders containers only: without `renderWidget` a
// placeholder shows the definition title; C3 passes real widget components
// through `renderWidget`. Per A3-M2 the grid passes NO data/pagination
// props into widgets — containers only, so a server-paginated table can
// never silently receive client-sort props from here (C3's contract).

import { useMemo, type ReactNode } from "react";
import {
  DndContext,
  KeyboardSensor,
  PointerSensor,
  closestCenter,
  useSensor,
  useSensors,
  type DragEndEvent,
} from "@dnd-kit/core";
import {
  SortableContext,
  rectSortingStrategy,
  sortableKeyboardCoordinates,
} from "@dnd-kit/sortable";

import { cn } from "@/shared/utils/cn";
import type {
  DashboardLayout,
  PlacedWidget,
  WidgetDefinition,
} from "@/lib/widgets/types";

import {
  moveAvailability,
  moveWidget,
  reorderWidgets,
  type WidgetMoveDirection,
} from "./layout-persistence";
import { WidgetPlacement } from "./widget-placement";

export type { WidgetMoveDirection } from "./layout-persistence";
export {
  DASHBOARD_LAYOUT_VERSION,
  clearLayout,
  loadLayout,
  moveAvailability,
  moveWidget,
  packPlacedWidgets,
  reorderWidgets,
  saveLayout,
  storageKeyForRole,
} from "./layout-persistence";

export interface DashboardGridProps {
  /** Current layout (controlled). `version` should be 1 (C1 contract). */
  layout: DashboardLayout;
  /** Widget definitions the placed widgets refer to, keyed by `id`. */
  widgets: readonly WidgetDefinition[];
  /** Called with the next layout on every reorder (drag or Move buttons). */
  onLayoutChange?: (layout: DashboardLayout) => void;
  /**
   * When true (default) widgets are reorderable (dnd-kit + Move buttons);
   * when false the grid is a static arrangement with no controls.
   */
  editable?: boolean;
  /**
   * Render a placed widget's content. Receives the placement and its
   * definition (undefined when no definition matches the placed id).
   * Defaults to a title placeholder container (C2 containers only; C3
   * supplies the real widget components).
   */
  renderWidget?: (args: {
    placed: PlacedWidget;
    definition: WidgetDefinition | undefined;
  }) => ReactNode;
  className?: string;
  "aria-label"?: string;
}

function DefaultWidgetContent({
  placed,
  definition,
}: {
  placed: PlacedWidget;
  definition: WidgetDefinition | undefined;
}) {
  return (
    <div className="flex h-full flex-col gap-1 p-4">
      <p className="font-medium break-words">
        {definition?.title ?? placed.widgetId}
      </p>
      {definition && (
        <p className="text-xs text-muted-foreground">{definition.type}</p>
      )}
    </div>
  );
}

export function DashboardGrid({
  layout,
  widgets,
  onLayoutChange,
  editable = true,
  renderWidget,
  className,
  "aria-label": ariaLabel = "Dashboard",
}: DashboardGridProps) {
  const definitionsById = useMemo(() => {
    const map = new Map<string, WidgetDefinition>();
    for (const definition of widgets) {
      map.set(definition.id, definition);
    }
    return map;
  }, [widgets]);

  // PointerSensor delay = touch long-press activation (250ms per brief;
  // the plan's 500ms is superseded). Mouse drags also wait 250ms, which
  // keeps accidental drags starting from widget controls rare, and the
  // Move buttons remain the guaranteed path on every pointer type.
  const sensors = useSensors(
    useSensor(PointerSensor, {
      activationConstraint: { delay: 250, tolerance: 5 },
    }),
    useSensor(KeyboardSensor, {
      coordinateGetter: sortableKeyboardCoordinates,
    }),
  );

  const emit = (nextWidgets: PlacedWidget[]) => {
    onLayoutChange?.({ ...layout, widgets: nextWidgets });
  };

  const handleMove = (widgetId: string, dir: WidgetMoveDirection) => {
    if (!moveAvailability(layout.widgets, widgetId)[dir]) return;
    emit(moveWidget(layout.widgets, widgetId, dir));
  };

  const handleDragEnd = (event: DragEndEvent) => {
    const { active, over } = event;
    if (!over || active.id === over.id) return;
    emit(
      reorderWidgets(
        layout.widgets,
        String(active.id),
        String(over.id),
      ),
    );
  };

  const items = layout.widgets.map((placed) => {
    const definition = definitionsById.get(placed.widgetId);
    const title = definition?.title ?? placed.widgetId;
    return (
      <WidgetPlacement
        key={placed.widgetId}
        placed={placed}
        title={title}
        editable={editable}
        canMove={moveAvailability(layout.widgets, placed.widgetId)}
        onMove={(dir) => handleMove(placed.widgetId, dir)}
      >
        {renderWidget ? (
          renderWidget({ placed, definition })
        ) : (
          <DefaultWidgetContent placed={placed} definition={definition} />
        )}
      </WidgetPlacement>
    );
  });

  const grid = (
    <div
      data-dashboard-grid
      aria-label={ariaLabel}
      className={cn("grid auto-rows-[5rem] grid-cols-12 gap-4", className)}
    >
      {items}
    </div>
  );

  if (!editable) {
    return grid;
  }

  return (
    <DndContext
      sensors={sensors}
      collisionDetection={closestCenter}
      onDragEnd={handleDragEnd}
    >
      <SortableContext
        items={layout.widgets.map((widget) => widget.widgetId)}
        strategy={rectSortingStrategy}
      >
        {grid}
      </SortableContext>
    </DndContext>
  );
}
