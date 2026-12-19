import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { GoalsTab } from "@/modules/performance/ui/GoalsTab";
import { ReviewDialog } from "@/modules/performance/ui/ReviewDialog";
import {
  flattenPerformanceGoalPages,
  nextPerformanceGoalsPage,
} from "@/modules/performance/ui/performance-pagination";
import type { GoalDTO, PerformanceReviewDTO } from "@/modules/performance/types";

// PERF-02 (clear saved strengths/improvements) and PERF-03 (goals pagination).

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

function mockGet(handler: (url: string) => unknown) {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => handler(url)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function mockPatch(handler: (url: string, body: unknown) => unknown) {
  const spy = spyOn(api, "patch").mockImplementation((async (url: string, body: unknown) => handler(url, body)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function setTenantPermissions(permissions: string[], employeeId: string = "e1") {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1", name: "Test User", email: "test@example.com", role: "EMPLOYEE",
        status: "ACTIVE", employeeId, mustChangePassword: false,
      },
      tenant: {
        id: "tn1", name: "Acme", slug: "acme", logoText: null, brandColor: "#111111",
        status: "ACTIVE", planName: "Pro", planKey: "pro", trialEndsAt: null,
        features: { performance: true }, maintenance: null,
      },
      permissions,
      planModules: ["performance"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const filledReview: PerformanceReviewDTO = {
  id: "r1", employeeId: "e2", employeeName: "Ada Lovelace", employeeCode: "E001",
  reviewerId: "e1", reviewerName: "Grace Hopper", cycleName: "H1 2026",
  periodStart: "2026-01-01", periodEnd: "2026-06-30", status: "IN_PROGRESS",
  dueDate: null, ratings: {}, overallRating: 4, strengths: "Ships fast",
  improvements: "Write docs", employeeComment: null, submittedAt: null, acknowledgedAt: null,
};

describe("PERF-02 — clearing saved strengths/improvements sends explicit empty strings", () => {
  test("Save draft sends strengths: '' and improvements: '' after clearing both fields", async () => {
    setTenantPermissions(["performance:write"]);
    const patchSpy = mockPatch(() => ({ ...filledReview, strengths: "", improvements: "" }));
    render(<ReviewDialog review={filledReview} onClose={() => {}} />, { wrapper: makeWrapper() });

    fireEvent.change(screen.getByLabelText("Strengths"), { target: { value: "" } });
    fireEvent.change(screen.getByLabelText("Areas to improve"), { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));

    await waitFor(() => expect(patchSpy).toHaveBeenCalled());
    const body = patchSpy.mock.calls[0][1] as Record<string, unknown>;
    expect(body.strengths).toBe("");
    expect(body.improvements).toBe("");
  });

  test("Submit review sends explicit empty strings for cleared fields too", async () => {
    setTenantPermissions(["performance:write"]);
    const patchSpy = mockPatch(() => ({ ...filledReview, status: "SUBMITTED" }));
    render(<ReviewDialog review={filledReview} onClose={() => {}} />, { wrapper: makeWrapper() });

    fireEvent.change(screen.getByLabelText("Strengths"), { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "Submit review" }));

    await waitFor(() => expect(patchSpy).toHaveBeenCalled());
    const body = patchSpy.mock.calls[0][1] as Record<string, unknown>;
    expect(body.strengths).toBe("");
    expect(body.action).toBe("submit");
    // Untouched improvement text is still sent as its saved value.
    expect(body.improvements).toBe("Write docs");
  });

  test("untouched null fields stay omitted from the payload", async () => {
    setTenantPermissions(["performance:write"]);
    const patchSpy = mockPatch(() => filledReview);
    render(
      <ReviewDialog
        review={{ ...filledReview, strengths: null, improvements: null }}
        onClose={() => {}}
      />,
      { wrapper: makeWrapper() },
    );

    fireEvent.change(screen.getByLabelText("Strengths"), { target: { value: "  " } });
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));

    await waitFor(() => expect(patchSpy).toHaveBeenCalled());
    const body = patchSpy.mock.calls[0][1] as Record<string, unknown>;
    expect("strengths" in body).toBe(false);
    expect("improvements" in body).toBe(false);
  });
});

function goal(id: string, title: string): GoalDTO {
  return {
    id, employeeId: "e1", employeeName: "Ada Lovelace", title, description: null,
    metric: "hires", targetValue: 10, currentValue: 5, unit: "hires", progress: 50,
    status: "ON_TRACK", quarter: "2026-Q4", dueDate: null, parentGoalId: null,
    weight: 100, alignmentLevel: "INDIVIDUAL",
  };
}

describe("PERF-03 — goals paging helpers and Load more", () => {
  test("nextPerformanceGoalsPage advances while loaded rows are below the total", () => {
    expect(nextPerformanceGoalsPage(undefined)).toBeUndefined();
    expect(nextPerformanceGoalsPage({ rows: [], total: 120, page: 1, pageSize: 50 })).toBe(2);
    expect(nextPerformanceGoalsPage({ rows: [], total: 100, page: 2, pageSize: 50 })).toBeUndefined();
    expect(nextPerformanceGoalsPage({ rows: [], total: 0, page: 1, pageSize: 50 })).toBeUndefined();
  });

  test("flattenPerformanceGoalPages concatenates pages in order", () => {
    expect(
      flattenPerformanceGoalPages([
        { rows: [goal("g1", "A")], total: 2, page: 1, pageSize: 1 },
        { rows: [goal("g2", "B")], total: 2, page: 2, pageSize: 1 },
      ]).map((g) => g.id),
    ).toEqual(["g1", "g2"]);
  });

  test("GoalsTab loads the next server page and shows honest loaded-of-total count", async () => {
    setTenantPermissions([]);
    const getSpy = mockGet((url) => {
      if (url.includes("page=2")) {
        return { rows: [goal("g2", "Second page goal")], total: 51, page: 2, pageSize: 50 };
      }
      if (url.includes("/performance/goals")) {
        return { rows: [goal("g1", "First page goal")], total: 51, page: 1, pageSize: 50 };
      }
      throw new Error(`unexpected GET ${url}`);
    });
    render(<GoalsTab />, { wrapper: makeWrapper() });

    await screen.findByText("First page goal");
    expect(getSpy.mock.calls[0][0]).toContain("page=1");
    expect(getSpy.mock.calls[0][0]).toContain("pageSize=50");

    const loadMore = screen.getByRole("button", { name: "Load more goals (1 of 51)" });
    fireEvent.click(loadMore);

    await screen.findByText("Second page goal");
    expect(screen.getByText("First page goal")).not.toBeNull();
    expect(getSpy.mock.calls.some(([url]) => url.includes("page=2"))).toBe(true);
    expect(screen.queryByRole("button", { name: /Load more goals/ })).toBeNull();
  });
});
