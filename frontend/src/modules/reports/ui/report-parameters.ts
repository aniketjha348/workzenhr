// WorkZen HR — pure helpers for the report library/builder UI.
//
// Kept free of React so the interesting rules (date validation, export
// gating, definition conversion, share labels) are unit-tested directly.

import type {
  CustomReportRequest,
  CustomReportResult,
  SavedReportDefinition,
} from "../services/reports-api";

/** Strict YYYY-MM-DD calendar-date check (seeded URL params use this). */
export function isDateParam(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split("-").map(Number);
  const date = new Date(y, m - 1, d);
  return date.getFullYear() === y && date.getMonth() === m - 1 && date.getDate() === d;
}

/** Clamps a requested row cap into the backend's accepted 1..maxRows range. */
export function clampLimit(limit: number, maxRows: number): number {
  if (!Number.isFinite(limit)) return Math.min(500, maxRows);
  return Math.max(1, Math.min(Math.trunc(limit), maxRows));
}

/** A fresh, empty builder definition for one entity. */
export function emptyRequest(entityKey: string): CustomReportRequest {
  return {
    entity: entityKey,
    columns: [],
    filters: [],
    groupBy: null,
    aggregate: null,
    aggregateField: null,
    limit: null,
  };
}

/** Re-opens a saved definition through the same ad-hoc run path. */
export function requestFromSaved(definition: SavedReportDefinition): CustomReportRequest {
  return {
    entity: definition.entity,
    columns: definition.columns ?? [],
    filters: definition.filters ?? [],
    groupBy: definition.groupBy,
    aggregate: definition.aggregate,
    aggregateField: definition.aggregateField,
    limit: definition.limit,
  };
}

/**
 * The export contract: only a COMPLETE result may be exported. A truncated
 * result would silently drop rows, and a grouped result with suppressed
 * cohorts is still complete (the suppression is part of the data).
 */
export function canExportResult(result: CustomReportResult | null | undefined): boolean {
  return Boolean(result && !result.truncated);
}

/** Why export is disabled, or null when it is allowed. */
export function exportBlockedReason(result: CustomReportResult | null | undefined): string | null {
  if (!result) return "Run the report first.";
  if (result.truncated) return "Too many rows: narrow the filters before exporting.";
  return null;
}

const ROLE_LABELS: Record<string, string> = {
  OWNER: "Owner",
  HR_ADMIN: "HR admin",
  HR_MANAGER: "HR manager",
  DEPT_MANAGER: "Department manager",
  TEAM_LEAD: "Team lead",
  PAYROLL_ADMIN: "Payroll admin",
  RECRUITER: "Recruiter",
  EMPLOYEE: "Employee",
  CUSTOM: "Custom roles",
};

/** Human label for a shareable role code (unknown codes fall back to the code). */
export function shareRoleLabel(role: string): string {
  return ROLE_LABELS[role] ?? role;
}

/** Deep link that reopens the Saved tab focused on one report. */
export function savedReportDeepLink(basePath: string, id: string, origin?: string): string {
  const [path, query = ""] = basePath.split("?");
  const search = new URLSearchParams(query);
  search.set("tab", "saved");
  search.set("saved", id);
  const relative = `${path}?${search.toString()}`;
  return origin ? `${origin.replace(/\/+$/, "")}${relative}` : relative;
}

/** Short human summary of a definition for saved-report cards. */
export function definitionSummary(definition: SavedReportDefinition | null | undefined): string {
  if (!definition) return "Definition unavailable";
  const parts: string[] = [];
  if (definition.groupBy) {
    parts.push(`Grouped by ${definition.groupBy}`);
  } else if (definition.columns?.length) {
    parts.push(`${definition.columns.length} column${definition.columns.length === 1 ? "" : "s"}`);
  }
  if (definition.filters?.length) {
    parts.push(`${definition.filters.length} filter${definition.filters.length === 1 ? "" : "s"}`);
  }
  parts.push(definition.entity);
  return parts.join(" · ");
}
