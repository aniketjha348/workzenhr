// WorkZen HR — Reports module endpoints (pure functions, no React).
//
// One place owns the URL/body shapes of the report library, the custom
// builder and saved reports. Query hooks live in the UI files next to the
// screens that use them.

import { api } from "@/shared/middleware/client-api.client";

// ---------- catalog / parameters ----------

/** What a report actually accepts; the shared parameter bar renders per this. */
export type ReportParameter = "period" | "year" | "population";

export interface ReportDefinition {
  key: string;
  label: string;
  description: string;
  category: string;
  permission: string;
  custom: boolean;
  exportable: boolean;
  parameters: ReportParameter[];
}

export interface ReportCategory {
  key: string;
  label: string;
  reports: ReportDefinition[];
}

export interface ReportCatalog {
  categories: ReportCategory[];
  note: string;
}

/** Shared filter state of every report screen (URL-backed on the page). */
export interface ReportParams {
  from: string;
  to: string;
  year: string;
  departmentId: string;
  locationId: string;
  employmentType: string;
}

const POPULATION_KEYS: { key: keyof ReportParams; param: string }[] = [
  { key: "departmentId", param: "departmentId" },
  { key: "locationId", param: "locationId" },
  { key: "employmentType", param: "employmentType" },
];

/**
 * Serializes only the parameters a report declares. A report that does not
 * support population filters never receives them, so the UI can never imply
 * a filter the backend ignores.
 */
export function reportQueryString(
  params: Partial<ReportParams>,
  parameters: readonly string[],
): string {
  const search = new URLSearchParams();
  if (parameters.includes("period")) {
    if (params.from) search.set("from", params.from);
    if (params.to) search.set("to", params.to);
  }
  if (parameters.includes("year") && params.year) {
    search.set("year", params.year);
  }
  if (parameters.includes("population")) {
    for (const { key, param } of POPULATION_KEYS) {
      const value = params[key];
      if (value) search.set(param, value);
    }
  }
  return search.toString();
}

/** Appends a query string to a base URL (no dangling `?`). */
export function withQuery(base: string, queryString: string): string {
  return queryString ? `${base}${base.includes("?") ? "&" : "?"}${queryString}` : base;
}

// ---------- builder metadata ----------

export type ReportFieldType = "TEXT" | "NUMBER" | "DATE";

export interface ReportEntityField {
  key: string;
  label: string;
  type: ReportFieldType;
  filterable: boolean;
  groupable: boolean;
  aggregates: string[];
}

export interface ReportEntity {
  key: string;
  label: string;
  description: string;
  fields: ReportEntityField[];
}

export interface ReportBuilderMetadata {
  entities: ReportEntity[];
  operators: string[];
  aggregates: string[];
  shareableRoles: string[];
  minCohortSize: number;
  maxRows: number;
}

// ---------- custom report definition/result ----------

export interface CustomReportFilter {
  field: string;
  operator: string;
  value: string;
  valueTo: string | null;
}

export interface CustomReportRequest {
  entity: string;
  columns: string[];
  filters: CustomReportFilter[];
  groupBy: string | null;
  aggregate: string | null;
  aggregateField: string | null;
  limit: number | null;
}

export interface CustomReportColumn {
  key: string;
  label: string;
  type: ReportFieldType;
}

export type CustomReportRow = Record<string, unknown>;

export interface CustomReportResult {
  columns: CustomReportColumn[];
  rows: CustomReportRow[];
  totalRows: number;
  grouped: boolean;
  suppressedGroups: number;
  privacyNotice: string | null;
  truncated: boolean;
}

// ---------- saved reports ----------

export interface SavedReportDefinition {
  entity: string;
  columns: string[];
  filters: CustomReportFilter[];
  groupBy: string | null;
  aggregate: string | null;
  aggregateField: string | null;
  limit: number | null;
}

export interface SavedReportRow {
  id: string;
  name: string;
  description: string | null;
  definition: SavedReportDefinition | null;
  sharedRoles: string[];
  pinned: boolean;
  createdByEmail: string | null;
  createdByUserId: string | null;
  canEdit: boolean;
  sharedWithMe: boolean;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface SavedReportList {
  rows: SavedReportRow[];
  shareableRoles: string[];
}

export interface SavedReportRequest {
  name?: string | null;
  description?: string | null;
  sharedRoles?: string[] | null;
  pinned?: boolean | null;
  definition?: SavedReportDefinition | null;
}

// ---------- reads ----------

export function fetchReportCatalog() {
  return api.get<ReportCatalog>("/api/v1/tenant/reports/catalog");
}

export function fetchBuilderMetadata() {
  return api.get<ReportBuilderMetadata>("/api/v1/tenant/reports/builder/entities");
}

export function fetchSavedReports() {
  return api.get<SavedReportList>("/api/v1/tenant/reports/saved");
}

// ---------- runs / exports ----------

export function runCustomReport(body: CustomReportRequest) {
  return api.post<CustomReportResult>("/api/v1/tenant/reports/builder/run", body);
}

/** Server-side CSV of the complete result; the backend audits the export. */
export function exportCustomReport(body: CustomReportRequest) {
  return api.downloadPost(
    "/api/v1/tenant/reports/builder/run?format=csv",
    body,
    `custom-${body.entity.toLowerCase()}-report.csv`,
  );
}

export function runSavedReport(id: string) {
  return api.post<CustomReportResult>(`/api/v1/tenant/reports/saved/${id}/run`, {});
}

/** Server-side CSV of a saved report; the backend audits the export. */
export function exportSavedReport(row: SavedReportRow) {
  const filename = `${row.name.trim().replace(/[^a-z0-9]+/gi, "-").replace(/^-|-$/g, "").toLowerCase() || "saved-report"}.csv`;
  return api.download(`/api/v1/tenant/reports/saved/${row.id}/export`, filename);
}

// ---------- saved-report writes ----------

export function createSavedReport(body: SavedReportRequest) {
  return api.post<SavedReportRow>("/api/v1/tenant/reports/saved", body);
}

export function updateSavedReport(id: string, body: SavedReportRequest) {
  return api.patch<SavedReportRow>(`/api/v1/tenant/reports/saved/${id}`, body);
}

export function deleteSavedReport(id: string) {
  return api.del<{ id: string; deleted: boolean }>(`/api/v1/tenant/reports/saved/${id}`);
}
