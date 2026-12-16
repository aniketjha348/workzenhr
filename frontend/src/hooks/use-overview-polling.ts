// Dashboard overview polling hook (Task B2, ledger P11-adjacent).
//
// Minimal API chosen over the brief's alternatives: a config-returning
// helper is not a hook, and useQueryClient().setQueryDefaults would be a
// global side effect outliving the component. Owning the query here keeps
// the DashboardPage call site one line. queryKey, fetcher and the caller's
// `enabled` gate are identical to the former inline query
// (DashboardPage.tsx:57-61); the only delta is the polling config below —
// visibility-gated 5-min refetch with no background polling, mirroring the
// NotificationBell load decision (B2 fix round 1 ruling, I1). Pass
// intervalMs:false to opt out.
import { useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import type { OverviewDTO } from "@/modules/reports/ui/DashboardShared";

export const OVERVIEW_QUERY_KEY = ["tenant", "overview"] as const;

/** Visible-tab refetch cadence for the dashboard overview. */
export const OVERVIEW_REFETCH_MS = 300_000;

export interface UseOverviewPollingOptions {
  /** Permission gate, as before (DashboardPage passes employees:read). */
  enabled?: boolean;
  /** Refetch interval while the tab is visible; false disables polling. */
  intervalMs?: number | false;
}

export function useOverviewPolling(options: UseOverviewPollingOptions = {}) {
  const { enabled = true, intervalMs = OVERVIEW_REFETCH_MS } = options;
  return useQuery({
    queryKey: OVERVIEW_QUERY_KEY,
    queryFn: () => api.get<OverviewDTO>("/api/v1/tenant/overview"),
    enabled,
    refetchInterval: () =>
      intervalMs !== false &&
      typeof document !== "undefined" &&
      document.visibilityState === "visible"
        ? intervalMs
        : false,
    refetchIntervalInBackground: false,
  });
}
