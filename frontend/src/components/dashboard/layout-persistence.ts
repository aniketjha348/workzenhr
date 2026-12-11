// Dashboard layout moves + persistence (Task C2, rulings P11, A3-M2).
//
// Pure move/reorder/pack logic plus localStorage persistence for C1
// `DashboardLayout`/`PlacedWidget` values. No React in here — the grid
// component (dashboard-grid.tsx) wires dnd-kit drag events onto
// `reorderWidgets` and keyboard Move buttons onto `moveWidget`, so both
// paths share identical, unit-tested semantics.
//
// Layout model (C2): widgets have a reading order (array order on the
// 12-column grid). A move swaps a widget with its neighbour and re-shelves
// every widget (`packPlacedWidgets`): left-to-right within a shelf, wrapping
// to a new shelf below the tallest widget of the row. Coordinates therefore
// always describe a valid, overlap-free tiling after any move. Free-form
// placement and resize are deferred (no resize in C2 per brief YAGNI).
//
// Persistence (C2): localStorage ONLY, keyed `wzh-dashboard:{role}`. There
// is no server sync endpoint (`/api/dashboard/layout` does not exist), so
// `saveLayout`/`loadLayout` are the whole story for now; C4 will pass its
// role default layouts as the `fallback` argument. Corrupt JSON, a schema
// version mismatch, a foreign role, or unavailable storage all fall back
// to the caller's initial layout — loading a dashboard must never crash.

import type { DashboardLayout, PlacedWidget } from "@/lib/widgets/types";

/** Layout schema version persisted by C2 (C1 `DashboardLayout.version` = 1). */
export const DASHBOARD_LAYOUT_VERSION = 1;

const STORAGE_PREFIX = "wzh-dashboard:";

/** localStorage key for a role's persisted layout. */
export function storageKeyForRole(role: string): string {
  return `${STORAGE_PREFIX}${role}`;
}

/** Minimal storage surface used here (real `Storage` or a test double). */
export interface LayoutStorage {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
  removeItem(key: string): void;
}

/** Keyboard/button move directions on the dashboard grid. */
export type WidgetMoveDirection = "up" | "down" | "left" | "right";

export interface WidgetMoveAvailability {
  up: boolean;
  down: boolean;
  left: boolean;
  right: boolean;
}

const GRID_COLUMNS = 12;

function clampSpan(value: number): number {
  if (!Number.isFinite(value)) return 1;
  return Math.min(GRID_COLUMNS, Math.max(1, Math.trunc(value)));
}

function clampRows(value: number): number {
  if (!Number.isFinite(value)) return 1;
  return Math.max(1, Math.trunc(value));
}

/**
 * Shelf-pack widgets in array (reading) order onto the 12-column grid:
 * fill a row left-to-right, then wrap below the tallest widget in the row.
 * Widths/heights are clamped to valid spans; inputs are not mutated.
 */
export function packPlacedWidgets(
  widgets: readonly PlacedWidget[],
): PlacedWidget[] {
  const packed: PlacedWidget[] = [];
  let x = 0;
  let y = 0;
  let rowHeight = 0;
  for (const widget of widgets) {
    const w = clampSpan(widget.w);
    const h = clampRows(widget.h);
    if (x + w > GRID_COLUMNS) {
      x = 0;
      y += rowHeight;
      rowHeight = 0;
    }
    packed.push({ widgetId: widget.widgetId, x, y, w, h });
    x += w;
    rowHeight = Math.max(rowHeight, h);
  }
  return packed;
}

function copyWidgets(widgets: readonly PlacedWidget[]): PlacedWidget[] {
  return widgets.map((widget) => ({ ...widget }));
}

/**
 * Which directions a widget can move: up/down follow reading order (any
 * neighbour), left/right stay within the widget's current row (same `y`),
 * so they are unavailable at row edges — "where grid rows permit".
 */
export function moveAvailability(
  widgets: readonly PlacedWidget[],
  widgetId: string,
): WidgetMoveAvailability {
  const index = widgets.findIndex((w) => w.widgetId === widgetId);
  if (index < 0) {
    return { up: false, down: false, left: false, right: false };
  }
  const current = widgets[index];
  const previous = widgets[index - 1];
  const next = widgets[index + 1];
  return {
    up: previous !== undefined,
    down: next !== undefined,
    left: previous !== undefined && previous.y === current.y,
    right: next !== undefined && next.y === current.y,
  };
}

/**
 * Move one widget one step in `dir` (swap with the neighbour in reading
 * order; left/right only within the same row), then re-shelf the layout.
 * Boundary and unknown-id moves return an unchanged copy. Pure: the input
 * array and its entries are never mutated.
 */
export function moveWidget(
  widgets: readonly PlacedWidget[],
  widgetId: string,
  dir: WidgetMoveDirection,
): PlacedWidget[] {
  const index = widgets.findIndex((w) => w.widgetId === widgetId);
  if (index < 0) return copyWidgets(widgets);
  const delta = dir === "up" || dir === "left" ? -1 : 1;
  const targetIndex = index + delta;
  if (targetIndex < 0 || targetIndex >= widgets.length) {
    return copyWidgets(widgets);
  }
  if (
    (dir === "left" || dir === "right") &&
    widgets[targetIndex].y !== widgets[index].y
  ) {
    return copyWidgets(widgets);
  }
  const swapped = copyWidgets(widgets);
  const [moved] = swapped.splice(index, 1);
  swapped.splice(targetIndex, 0, moved);
  return packPlacedWidgets(swapped);
}

/**
 * Drag-end reorder (dnd-kit `onDragEnd`): place the active widget at the
 * `over` widget's position, then re-shelf. Unknown/same ids are a no-op
 * copy. Pure, like `moveWidget`.
 */
export function reorderWidgets(
  widgets: readonly PlacedWidget[],
  activeId: string,
  overId: string,
): PlacedWidget[] {
  const fromIndex = widgets.findIndex((w) => w.widgetId === activeId);
  const toIndex = widgets.findIndex((w) => w.widgetId === overId);
  if (fromIndex < 0 || toIndex < 0 || fromIndex === toIndex) {
    return copyWidgets(widgets);
  }
  const next = copyWidgets(widgets);
  const [moved] = next.splice(fromIndex, 1);
  next.splice(toIndex, 0, moved);
  return packPlacedWidgets(next);
}

// ---------------------------------------------------------------------------
// Persistence
// ---------------------------------------------------------------------------

function resolveStorage(storage?: LayoutStorage): LayoutStorage | undefined {
  if (storage) return storage;
  try {
    const fromGlobal = (
      globalThis as { localStorage?: LayoutStorage }
    ).localStorage;
    if (fromGlobal) return fromGlobal;
  } catch {
    // Accessing localStorage itself can throw (blocked cookies); fall through.
  }
  try {
    if (typeof window !== "undefined") return window.localStorage;
  } catch {
    // Same as above — persistence is best-effort.
  }
  return undefined;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isNonNegativeInteger(value: unknown): value is number {
  return typeof value === "number" && Number.isInteger(value) && value >= 0;
}

/**
 * Keep only structurally valid placements (non-empty unique id, integer
 * coordinates within the 12-column grid), clamping widths that would run
 * past column 12. Returns undefined when `value` is not an array at all.
 */
function sanitizePlacedWidgets(
  value: unknown,
): PlacedWidget[] | undefined {
  if (!Array.isArray(value)) return undefined;
  const seen = new Set<string>();
  const sanitized: PlacedWidget[] = [];
  for (const entry of value) {
    if (!isRecord(entry)) continue;
    const { widgetId, x, y, w, h } = entry;
    if (typeof widgetId !== "string" || widgetId.trim() === "") continue;
    if (seen.has(widgetId)) continue;
    if (!isNonNegativeInteger(x) || x >= GRID_COLUMNS) continue;
    if (!isNonNegativeInteger(y)) continue;
    if (!isNonNegativeInteger(w) || w < 1) continue;
    if (!isNonNegativeInteger(h) || h < 1) continue;
    seen.add(widgetId);
    sanitized.push({
      widgetId,
      x,
      y,
      w: Math.min(w, GRID_COLUMNS - x),
      h,
    });
  }
  return sanitized;
}

/**
 * Parse + validate a stored layout JSON string for `role`. Returns
 * undefined on any problem (bad JSON, version mismatch, foreign role,
 * malformed shape) so callers can fall back — never throws.
 */
export function parseDashboardLayout(
  raw: string | null | undefined,
  role: string,
): DashboardLayout | undefined {
  if (!raw) return undefined;
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return undefined;
  }
  if (!isRecord(parsed)) return undefined;
  if (parsed.version !== DASHBOARD_LAYOUT_VERSION) return undefined;
  if (parsed.role !== role) return undefined;
  const widgets = sanitizePlacedWidgets(parsed.widgets);
  if (widgets === undefined) return undefined;
  return {
    role,
    version: DASHBOARD_LAYOUT_VERSION,
    widgets,
    ...(typeof parsed.userId === "string" && parsed.userId !== ""
      ? { userId: parsed.userId }
      : {}),
  };
}

/**
 * Persist a layout to localStorage under its role key. Best-effort:
 * returns false (never throws) when storage is unavailable/full/blocked.
 * Server sync does not exist yet — this is the whole C2 persistence story.
 */
export function saveLayout(
  layout: DashboardLayout,
  storage?: LayoutStorage,
): boolean {
  try {
    const target = resolveStorage(storage);
    if (!target) return false;
    target.setItem(storageKeyForRole(layout.role), JSON.stringify(layout));
    return true;
  } catch {
    return false;
  }
}

/**
 * Load the persisted layout for `role`, or `fallback` (the caller's
 * initial/role-default layout, C4) when nothing valid is stored. The
 * fallback is returned as-is (same reference) so callers can detect it.
 * Never throws.
 */
export function loadLayout(
  role: string,
  fallback: DashboardLayout,
  storage?: LayoutStorage,
): DashboardLayout {
  try {
    const source = resolveStorage(storage);
    if (!source) return fallback;
    const parsed = parseDashboardLayout(
      source.getItem(storageKeyForRole(role)),
      role,
    );
    return parsed ?? fallback;
  } catch {
    return fallback;
  }
}

/** Remove a role's persisted layout (reset-to-default). Never throws. */
export function clearLayout(role: string, storage?: LayoutStorage): void {
  try {
    resolveStorage(storage)?.removeItem(storageKeyForRole(role));
  } catch {
    // Best-effort, like save/load.
  }
}
