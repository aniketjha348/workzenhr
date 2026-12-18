"use client";

// One employee-picker source for every module. The options request (with its
// limit cap) was inlined in 20+ files with 9 different query keys, so the same
// list was refetched per page and the cap had as many fix sites as callers.
// Centralising it keeps key, cap and search semantics in one place.
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";

/** Backend hard cap for one options page (EmployeeController: limit <= 500). */
export const EMPLOYEE_OPTIONS_MAX = 500;

/**
 * Default page size = the backend cap (UX-01): the old 200 default silently cut
 * large tenants, and the response carries no total to detect it. Beyond the cap,
 * server-side `search` (already supported) is the way to reach anyone.
 */
export const EMPLOYEE_OPTIONS_LIMIT = EMPLOYEE_OPTIONS_MAX;

export interface EmployeeOptionsParams {
  /** ACTIVE / PROBATION / ...; omit for every non-deleted employee. */
  status?: string;
  /** Server-side name/code search (supported by the options endpoint). */
  search?: string;
  limit?: number;
  enabled?: boolean;
}

/** Stable key prefix shared by every caller, so `["tm","employees","options"]`
 *  invalidations still match all of them. */
export const EMPLOYEE_OPTIONS_QUERY_KEY = ["tm", "employees", "options"] as const;

/** Effective page size: never above the backend cap. */
export function clampEmployeeOptionsLimit(limit?: number): number {
  if (limit === undefined || limit === null) return EMPLOYEE_OPTIONS_LIMIT;
  return Math.max(1, Math.min(limit, EMPLOYEE_OPTIONS_MAX));
}

export function employeeOptionsQueryKey(params: EmployeeOptionsParams = {}) {
  return [
    ...EMPLOYEE_OPTIONS_QUERY_KEY,
    params.status ?? "ALL",
    params.search ?? "",
    clampEmployeeOptionsLimit(params.limit),
  ] as const;
}

/** Options endpoint path (search/status server-side, limit clamped to the cap). */
export function employeeOptionsPath(params: EmployeeOptionsParams = {}): string {
  const { status, search } = params;
  const qs = new URLSearchParams({ limit: String(clampEmployeeOptionsLimit(params.limit)) });
  if (status) qs.set("status", status);
  if (search) qs.set("search", search);
  return `/api/v1/tenant/employees/options?${qs.toString()}`;
}

export function useEmployeeOptions(params: EmployeeOptionsParams = {}) {
  const { status, search, enabled = true } = params;
  const limit = clampEmployeeOptionsLimit(params.limit);
  return useQuery({
    queryKey: employeeOptionsQueryKey({ status, search, limit }),
    queryFn: async () => {
      const data = await api.get<{ rows: EmployeeOptionDTO[] }>(
        employeeOptionsPath({ status, search, limit }),
      );
      return data.rows;
    },
    enabled,
    staleTime: 5 * 60_000,
    // Search-as-you-type: keep the previous page visible while the next
    // query runs instead of flashing a skeleton on every keystroke.
    ...(search ? { placeholderData: keepPreviousData } : {}),
  });
}
