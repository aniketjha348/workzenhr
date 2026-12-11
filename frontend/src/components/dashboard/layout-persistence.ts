// Dashboard layout moves + persistence (Task C2, rulings P11, A3-M2).
//
// Pure move/reorder/pack logic plus localStorage persistence for C1
// `DashboardLayout`/`PlacedWidget` values. No React in here — the grid
// component (dashboard-grid.tsx) wires dnd-kit drag events onto
// `reorderWidgets` and keyboard Move buttons onto `moveWidget`, so both
// paths share identical, unit-tested semantics.
//
// Layout model (C2, fix round 1 / I1): widgets have a reading order (array
// order on the 12-column grid) AND explicit placements. A move/drag
// exchanges placement geometry (x/y/w/h) ONLY among the widgets involved
// in the reorder — untouched widgets keep their exact placement objects,
// gaps and stagger included. Exchanging whole slots (rather than origins
// only) preserves the layout's rectangle multiset, so no move can create
// overlaps or out-of-bounds placements for any size combination.
// `packPlacedWidgets` is NOT used by move/reorder paths; it remains an
// explicit opt-in normaliser for callers seeding brand-new layouts (e.g.
// C4 constructing a layout), never applied automatically on load either —
// loading sanitises structurally but preserves stored coordinates.
// Free-form placement and resize are deferred (no resize in C2 per brief).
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
 *
 * Explicit normaliser ONLY (fix round 1 / I1): callers seeding a brand-new
 * layout may pack it once. Move, reorder and load paths must NOT call this
 * — they preserve existing coordinates (see module header).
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

/** Placement geometry of a widget (everything except its identity). */
type WidgetGeometry = Omit<PlacedWidget, "widgetId">;

function withGeometry(
  widget: PlacedWidget,
  geometry: WidgetGeometry,
): PlacedWidget {
  return { widgetId: widget.widgetId, ...geometry };
}

function geometryOf(widget: PlacedWidget): WidgetGeometry {
  const { x, y, w, h } = widget;
  return { x, y, w, h };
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
 * order; left/right only within the same row). Only the two involved
 * widgets exchange placement geometry (x/y/w/h slots swapped, identities
 * kept); every other placement object is passed through untouched —
 * same reference, gaps/stagger preserved (fix round 1 / I1). Boundary
 * and unknown-id moves return an unchanged copy. Pure: inputs are never
 * mutated.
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
  const next = [...widgets];
  next[index] = withGeometry(widgets[index], geometryOf(widgets[targetIndex]));
  next[targetIndex] = withGeometry(
    widgets[targetIndex],
    geometryOf(widgets[index]),
  );
  // Array order follows the geometry swap so DOM/reading order matches
  // the visual slot order.
  const [moved] = next.splice(index, 1);
  next.splice(targetIndex, 0, moved);
  return next;
}

/**
 * Drag-end reorder (dnd-kit `onDragEnd`): place the active widget at the
 * `over` widget's position, rotating slot geometry among the widgets in
 * the affected index range only (each keeps its identity, takes the
 * geometry of the slot it lands in). Widgets outside that range are
 * passed through untouched — same placement object references, gaps and
 * stagger preserved (fix round 1 / I1). Unknown/same ids are a no-op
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
  const rangeStart = Math.min(fromIndex, toIndex);
  const rangeEnd = Math.max(fromIndex, toIndex);
  // Slot geometries in current array order for the affected range.
  const slotGeometries = widgets
    .slice(rangeStart, rangeEnd + 1)
    .map(geometryOf);
  const next = [...widgets];
  const [moved] = next.splice(fromIndex, 1);
  next.splice(toIndex, 0, moved);
  for (let i = rangeStart; i <= rangeEnd; i += 1) {
    next[i] = withGeometry(next[i], slotGeometries[i - rangeStart]);
  }
  return next;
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
