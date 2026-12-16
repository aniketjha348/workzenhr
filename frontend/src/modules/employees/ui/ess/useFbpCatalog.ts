"use client";

// ESS — session-scoped FBP catalog (backend slice U1, LANDED — verified
// against `FbpController.listOwnCatalog` + `FbpCatalogResponse` +
// `FbpServiceImpl.listCatalog` at F14 finish):
//   GET /api/v1/tenant/payroll/fbp-allocations/me/catalog   (no query params)
//     -> bare FbpCatalogResponse[] {planId, planName, heads[]}
//        Head = {componentId, componentKey, label, category,
//                monthlyLimit, restrictOverride}
// Session-forced (tenant session + linked employee via
// `requireEmployeeId()`), deliberately NO payroll:read_all — unlike the
// HR catalog (GET /fbp-plans) — so a new employee with zero allocations
// can make a first choice from ESS. Only ACTIVE plans with at least one
// head whose salary component is still live appear (deleted-component
// heads and head-less plans are dropped server-side; heads arrive in
// plan sort order); the list is tenant-wide, not narrowed per employee.
//
// Consumption stays optional enrichment at the card: any failure
// (unlinked session 400, network, transient error) is swallowed and the
// ESS card falls back to heads derived from the employee's own
// allocation rows (the pre-U1 behaviour). The 4xx-no-retry query-client
// default keeps a failure to a single quiet request per mount.

import { useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import type { FbpCatalogHeadDTO, FbpCatalogPlanDTO } from "@/modules/payroll/types";

export const FBP_CATALOG_PATH = "/api/v1/tenant/payroll/fbp-allocations/me/catalog";
export const ESS_FBP_CATALOG_QUERY_KEY = ["ess", "fbp-catalog"] as const;

// ------------------------------------------------------------------
// Normalizer. Canonical wire shape is the landed U1
// `FbpCatalogResponse[]`; alias field names (`id`/`name`/`components`,
// `FbpPlanResponse`-style) and `{rows}`/`{plans}`/`{catalog}` envelopes
// are tolerated as a safety net, mirroring `normalizeFbpList` /
// `normalizeFbpProofList` in payroll. Wire order is preserved (the
// backend already returns heads in plan sort order).
// ------------------------------------------------------------------

function asRecord(value: unknown): Record<string, unknown> | null {
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null;
}

function strField(rec: Record<string, unknown>, keys: string[]): string | null {
  for (const key of keys) {
    const v = rec[key];
    if (typeof v === "string" && v.trim() !== "") return v;
  }
  return null;
}

function numField(rec: Record<string, unknown>, keys: string[]): number | null {
  for (const key of keys) {
    const v = rec[key];
    const n = typeof v === "number" ? v : typeof v === "string" ? Number(v) : NaN;
    if (Number.isFinite(n)) return n;
  }
  return null;
}

function boolField(rec: Record<string, unknown>, keys: string[]): boolean | null {
  for (const key of keys) {
    if (typeof rec[key] === "boolean") return rec[key] as boolean;
  }
  return null;
}

function normalizeCatalogHead(raw: unknown): FbpCatalogHeadDTO | null {
  const rec = asRecord(raw);
  if (!rec) return null;
  // Canonical landed `Head` carries `componentId` (no row id to confuse
  // it with); `componentId` still wins over `id` for alias variants.
  const componentId = strField(rec, ["componentId", "salaryComponentId", "id"]);
  if (!componentId) return null;
  return {
    componentId,
    componentKey: strField(rec, ["componentKey", "key"]),
    label: strField(rec, ["label", "componentName", "name"]),
    category: strField(rec, ["category"]),
    monthlyLimit: numField(rec, ["monthlyLimit", "limit", "maxMonthly"]),
    restrictOverride: boolField(rec, ["restrictOverride", "restrict", "allOrNothing"]),
  };
}

function normalizeCatalogPlan(raw: unknown): FbpCatalogPlanDTO | null {
  const rec = asRecord(raw);
  if (!rec) return null;
  const planId = strField(rec, ["planId", "id"]);
  if (!planId) return null;
  const rawHeads = Array.isArray(rec.heads)
    ? rec.heads
    : Array.isArray(rec.components)
      ? rec.components
      : [];
  return {
    planId,
    planName: strField(rec, ["planName", "name", "label"]) ?? `FBP plan ${planId.slice(0, 8)}`,
    heads: rawHeads
      .map(normalizeCatalogHead)
      .filter((h): h is FbpCatalogHeadDTO => h !== null),
  };
}

/** Maps any catalog payload variant onto canonical catalog plans. */
export function normalizeFbpCatalog(payload: unknown): FbpCatalogPlanDTO[] {
  const rec = asRecord(payload);
  const list = Array.isArray(payload)
    ? payload
    : Array.isArray(rec?.plans)
      ? (rec.plans as unknown[])
      : Array.isArray(rec?.rows)
        ? (rec.rows as unknown[])
        : Array.isArray(rec?.catalog)
          ? (rec.catalog as unknown[])
          : null;
  if (!list) return [];
  return list
    .map(normalizeCatalogPlan)
    .filter((p): p is FbpCatalogPlanDTO => p !== null);
}

/**
 * Own-user FBP catalog for the ESS card. Session-scoped server-side (the
 * employee comes from the session; no params). Errors are left on the
 * query — callers treat a failed/empty catalog as "unavailable" and
 * degrade to allocation-derived heads rather than surfacing an error.
 */
export function useEssFbpCatalog(enabled: boolean) {
  return useQuery({
    queryKey: ESS_FBP_CATALOG_QUERY_KEY,
    queryFn: async () =>
      normalizeFbpCatalog(await api.get<unknown>(FBP_CATALOG_PATH)),
    enabled,
    staleTime: 5 * 60_000,
  });
}
