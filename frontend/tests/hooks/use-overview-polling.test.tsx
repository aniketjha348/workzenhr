import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { renderHook, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import {
  OVERVIEW_QUERY_KEY,
  OVERVIEW_REFETCH_MS,
  useOverviewPolling,
} from "@/hooks/use-overview-polling";
import { api } from "@/shared/middleware/client-api.client";
import type { OverviewDTO } from "@/modules/reports/ui/DashboardShared";

// B2: thin wrapper owning the dashboard overview query formerly inline in
// DashboardPage.tsx:57-61 (key ["tenant","overview"], same fetcher). The only
// intended delta is the polling config (visibility-gated refetchInterval,
// house pattern from AttendanceToday/PollsPage); disable via intervalMs:false.

const OVERVIEW_STUB = { kpis: { totalEmployees: 3 } } as unknown as OverviewDTO;

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function stubApiGet() {
  const spy = spyOn(api, "get").mockImplementation((async () => OVERVIEW_STUB) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

describe("useOverviewPolling — constants", () => {
  test("query key + refetch interval config", () => {
    expect(OVERVIEW_QUERY_KEY).toEqual(["tenant", "overview"]);
    expect(OVERVIEW_REFETCH_MS).toBe(300_000);
  });
});

describe("useOverviewPolling — query behavior (DashboardPage.tsx:57-61 preserved)", () => {
  test("fetches the identical overview endpoint and resolves data", async () => {
    const spy = stubApiGet();
    const { result } = renderHook(() => useOverviewPolling(), { wrapper: makeWrapper() });
    await waitFor(() => expect(result.current.data).toEqual(OVERVIEW_STUB));
    expect(spy).toHaveBeenCalled();
    expect(spy.mock.calls[0][0]).toBe("/api/v1/tenant/overview");
  });

  test("enabled:false does not fetch (permission gate stays in DashboardPage)", () => {
    const spy = stubApiGet();
    const { result } = renderHook(() => useOverviewPolling({ enabled: false }), {
      wrapper: makeWrapper(),
    });
    expect(spy).not.toHaveBeenCalled();
    expect(result.current.fetchStatus).toBe("idle");
  });
});
