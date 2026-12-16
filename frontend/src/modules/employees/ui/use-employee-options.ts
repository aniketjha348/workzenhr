"use client";

// One employee-picker source for every module. The options request (with its
// limit cap) was inlined in 20+ files with 9 different query keys, so the same
// list was refetched per page and the cap had as many fix sites as callers.
// Centralising it keeps key, cap and search semantics in one place.
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";

/** Backend hard cap for one options page (EmployeeController: limit <= 500). */
export const EMPLOYEE_OPTIONS_LIMIT = 200;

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

export function employeeOptionsQueryKey(params: EmployeeOptionsParams = {}) {
  return [
    ...EMPLOYEE_OPTIONS_QUERY_KEY,
    params.status ?? "ALL",
    params.search ?? "",
    params.limit ?? EMPLOYEE_OPTIONS_LIMIT,
  ] as const;
}

export function useEmployeeOptions(params: EmployeeOptionsParams = {}) {
  const { status, search, limit = EMPLOYEE_OPTIONS_LIMIT, enabled = true } = params;
  return useQuery({
    queryKey: employeeOptionsQueryKey({ status, search, limit }),
    queryFn: async () => {
      const qs = new URLSearchParams({ limit: String(limit) });
      if (status) qs.set("status", status);
      if (search) qs.set("search", search);
      const data = await api.get<{ rows: EmployeeOptionDTO[] }>(
        `/api/v1/tenant/employees/options?${qs.toString()}`,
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
