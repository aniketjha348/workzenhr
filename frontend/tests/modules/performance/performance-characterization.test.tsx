import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { CyclesTab } from "@/modules/performance/ui/CyclesTab";
import { GoalsTab } from "@/modules/performance/ui/GoalsTab";
import { StarRating } from "@/modules/performance/ui/StarRating";
import { ReviewDialog } from "@/modules/performance/ui/ReviewDialog";
import { CreateReviewDialog } from "@/modules/performance/ui/CreateReviewDialog";
import { CreateGoalDialog } from "@/modules/performance/ui/CreateGoalDialog";
import { UpdateGoalDialog } from "@/modules/performance/ui/UpdateGoalDialog";
import type { GoalDTO, PerformanceReviewDTO } from "@/modules/performance/types";

// Task F (Performance) characterization — P14 audit-and-fix. Written RED
// first; P01 (High) landed before any other Performance change.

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

function silenceConsoleError() {
  const spy = spyOn(console, "error").mockImplementation(() => {});
  restores.push(() => spy.mockRestore());
}

function setTenantPermissions(permissions: string[], employeeId: string | null = "e1") {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Test User",
        email: "test@example.com",
        role: "EMPLOYEE",
        status: "ACTIVE",
        employeeId,
        mustChangePassword: false,
      },
      tenant: {
        id: "tn1",
        name: "Acme",
        slug: "acme",
        logoText: null,
        brandColor: "#111111",
        status: "ACTIVE",
        planName: "Pro",
        planKey: "pro",
        trialEndsAt: null,
        features: { performance: true },
        maintenance: null,
      },
      permissions,
      planModules: ["performance"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const goal: GoalDTO = {
  id: "g1",
  employeeId: "e1",
  employeeName: "Ada Lovelace",
  title: "Close hiring plan",
  description: null,
  metric: "hires",
  targetValue: 10,
  currentValue: 14,
  unit: "hires",
  progress: 140,
  status: "ON_TRACK",
  quarter: "2026-Q4",
  dueDate: null,
  parentGoalId: null,
  weight: 100,
  alignmentLevel: "INDIVIDUAL",
};

const review: PerformanceReviewDTO = {
  id: "r1",
  employeeId: "e1",
  employeeName: "Ada Lovelace",
  employeeCode: "E001",
  reviewerId: "e1",
  reviewerName: "Ada Lovelace",
  cycleName: "H1 2026",
  periodStart: "2026-01-01",
  periodEnd: "2026-06-30",
  status: "IN_PROGRESS",
  dueDate: null,
  ratings: {},
  overallRating: null,
  strengths: null,
  improvements: null,
  employeeComment: null,
  submittedAt: null,
  acknowledgedAt: null,
};

describe("P01 (High) — CyclesTab progressbar accessible name", () => {
  test("progressbar is named 'Reviews submitted for <cycle>: submitted of total'", async () => {
    mockGet((url) => {
      if (url.includes("/performance/overview"))
        return { cycles: [{ cycleName: "H1 2026", total: 10, submitted: 3, acknowledged: 1 }], myGoals: [], myReviews: [] };
      if (url.includes("/performance/cycles")) return [];
      if (url.includes("/performance/templates")) return [];
      if (url.includes("/feedback/mine")) return [];
      throw new Error(`unexpected GET ${url}`);
    });
    render(<CyclesTab />, { wrapper: makeWrapper() });
    const bar = await screen.findByRole("progressbar", { name: /Reviews submitted for H1 2026: 3 of 10/ });
    expect(bar.getAttribute("aria-valuenow")).toBe("30");
  });

  test("P16: cycle + card titles are <h3> headings", async () => {
    mockGet((url) => {
      if (url.includes("/performance/overview"))
        return { cycles: [{ cycleName: "H1 2026", total: 10, submitted: 3, acknowledged: 1 }], myGoals: [], myReviews: [] };
      if (url.includes("/performance/cycles")) return [];
      if (url.includes("/performance/templates")) return [];
      if (url.includes("/feedback/mine")) return [];
      throw new Error(`unexpected GET ${url}`);
    });
    render(<CyclesTab />, { wrapper: makeWrapper() });
    await screen.findByRole("progressbar", { name: /Reviews submitted for/ });
    expect(screen.getByRole("heading", { name: "H1 2026" }).tagName).toBe("H3");
    expect(screen.getByRole("heading", { name: "My goals" }).tagName).toBe("H3");
    expect(screen.getByRole("heading", { name: "My reviews" }).tagName).toBe("H3");
  });
});

describe("P03 + P04 + P11 — StarRating visibility and semantics", () => {
  test("read-only: role=img 'n of 5 stars'; unfilled star uses text-muted-foreground", () => {
    const { container } = render(<StarRating value={2} />);
    expect(screen.getByRole("img", { name: "2 of 5 stars" })).not.toBeNull();
    const svgs = [...container.querySelectorAll("svg")];
    expect(svgs.length).toBe(5);
    const unfilled = svgs[4].getAttribute("class") ?? "";
    expect(unfilled).toContain("text-muted-foreground");
    expect(unfilled).not.toContain("text-neutral-foreground");
  });

  test("read-only null value: '0 of 5 stars'", () => {
    render(<StarRating value={null} />);
    expect(screen.getByRole("img", { name: "0 of 5 stars" })).not.toBeNull();
  });

  test("interactive: radiogroup 'Rating' with checked radio; star buttons min-h-11 on mobile", () => {
    render(<StarRating value={3} onChange={() => {}} />);
    expect(screen.getByRole("radiogroup", { name: "Rating" })).not.toBeNull();
    const r3 = screen.getByRole("radio", { name: "Rate 3 of 5" });
    expect(r3.getAttribute("aria-checked")).toBe("true");
    expect(screen.getByRole("radio", { name: "Rate 1 of 5" }).getAttribute("aria-checked")).toBe("false");
    expect(r3.className).toContain("max-sm:min-h-11");
    expect(r3.className).toContain("max-sm:min-w-11");
  });
});

describe("P02 + P16 + P14 anchor — GoalsTab progressbar, heading, scope clamp", () => {
  test("goal bar is a clamped progressbar named 'Progress on <title>'; title is <h3>", async () => {
    setTenantPermissions([]);
    mockGet((url) => {
      if (url.includes("/performance/goals")) return { rows: [goal], total: 1, page: 1, pageSize: 100 };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<GoalsTab />, { wrapper: makeWrapper() });
    const bar = await screen.findByRole("progressbar", { name: /Progress on Close hiring plan/ });
    expect(bar.getAttribute("aria-valuenow")).toBe("100");
    expect(bar.getAttribute("aria-valuemax")).toBe("100");
    expect(bar.getAttribute("aria-valuemin")).toBe("0");
    expect(screen.getByRole("heading", { name: "Close hiring plan" }).tagName).toBe("H3");
  });

  test("P14 characterization: without performance:read_all there is no 'Everyone' scope", async () => {
    setTenantPermissions([]);
    mockGet((url) => {
      if (url.includes("/performance/goals")) return { rows: [goal], total: 1, page: 1, pageSize: 100 };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<GoalsTab />, { wrapper: makeWrapper() });
    await screen.findByText("Close hiring plan");
    expect(screen.queryByRole("button", { name: "Everyone" }) === null).toBe(true);
  });
});

describe("P10 — Segmented selected option exposes aria-pressed", () => {
  test("selected option aria-pressed=true, others false", () => {
    render(
      <Segmented
        options={[
          { value: "mine", label: "Mine" },
          { value: "all", label: "Everyone" },
        ]}
        value="mine"
        onChange={() => {}}
      />,
    );
    expect(screen.getByRole("button", { name: "Mine" }).getAttribute("aria-pressed")).toBe("true");
    expect(screen.getByRole("button", { name: "Everyone" }).getAttribute("aria-pressed")).toBe("false");
  });
});

describe("P05 — employee/reviewer/owner select loading, error and empty states", () => {
  test("CreateReviewDialog: loading placeholder + hint while options queries are pending", async () => {
    mockGet(() => new Promise(() => {}));
    render(<CreateReviewDialog open onOpenChange={() => {}} />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Loading employees…")).not.toBeNull();
    expect(screen.getByRole("combobox", { name: "Employee" })).not.toBeNull();
  });

  test("CreateReviewDialog: options error surfaces InlineErrorMessage, not a silent empty select", async () => {
    silenceConsoleError();
    mockGet(() => {
      throw new Error("Directory boom");
    });
    render(<CreateReviewDialog open onOpenChange={() => {}} />, { wrapper: makeWrapper() });
    expect((await screen.findAllByText("Directory boom")).length >= 1).toBe(true);
    expect(screen.getAllByRole("alert").length >= 1).toBe(true);
  });

  test("CreateReviewDialog: empty options show 'No employees found' hint", async () => {
    mockGet(() => ({ rows: [] }));
    render(<CreateReviewDialog open onOpenChange={() => {}} />, { wrapper: makeWrapper() });
    expect(await screen.findByText("No employees found.")).not.toBeNull();
  });

  test("CreateGoalDialog (canAssign): owner options error surfaces InlineErrorMessage", async () => {
    silenceConsoleError();
    mockGet(() => {
      throw new Error("Directory boom");
    });
    render(<CreateGoalDialog open onOpenChange={() => {}} defaultQuarter="2026-Q4" canAssign />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Directory boom")).not.toBeNull();
  });
});

describe("P06 — CreateReviewDialog field hints (cycle length, date order)", () => {
  test("1-char cycle name: aria-invalid + describedby hint; reversed dates flag period end", async () => {
    mockGet(() => ({ rows: [] }));
    render(<CreateReviewDialog open onOpenChange={() => {}} />, { wrapper: makeWrapper() });
    // Wait for queries to settle so hints below selects are stable.
    await screen.findByText("No employees found.");

    const cycle = screen.getByLabelText(/Cycle name/);
    fireEvent.change(cycle, { target: { value: "A" } });
    await waitFor(() => expect(cycle.getAttribute("aria-invalid")).toBe("true"));
    const cycleHintId = cycle.getAttribute("aria-describedby");
    expect(cycleHintId).not.toBeNull();
    expect(document.getElementById(cycleHintId ?? "")?.textContent).toMatch(/at least 2/i);

    const start = screen.getByLabelText(/Period start/);
    const end = screen.getByLabelText(/Period end/);
    fireEvent.change(start, { target: { value: "2027-06-01" } });
    fireEvent.change(end, { target: { value: "2027-01-01" } });
    await waitFor(() => expect(end.getAttribute("aria-invalid")).toBe("true"));
    const endHintId = end.getAttribute("aria-describedby");
    expect(document.getElementById(endHintId ?? "")?.textContent).toMatch(/on or after period start/i);
  });
});

describe("P07 — CreateGoalDialog field hints (title, metric, target)", () => {
  test("short title and non-positive target are aria-invalid with describedby hints; metric hint is associated", async () => {
    render(<CreateGoalDialog open onOpenChange={() => {}} defaultQuarter="2026-Q4" canAssign={false} />, { wrapper: makeWrapper() });

    const title = screen.getByLabelText(/^Title/);
    fireEvent.change(title, { target: { value: "ab" } });
    await waitFor(() => expect(title.getAttribute("aria-invalid")).toBe("true"));
    expect(document.getElementById(title.getAttribute("aria-describedby") ?? "")?.textContent).toMatch(/at least 3/i);

    const target = screen.getByLabelText(/Target value/);
    fireEvent.change(target, { target: { value: "0" } });
    await waitFor(() => expect(target.getAttribute("aria-invalid")).toBe("true"));
    expect(document.getElementById(target.getAttribute("aria-describedby") ?? "")?.textContent).toMatch(/greater than 0/i);

    const metric = screen.getByLabelText(/^Metric/);
    const metricHintId = metric.getAttribute("aria-describedby");
    expect(metricHintId).not.toBeNull();
    expect(document.getElementById(metricHintId ?? "")?.textContent).toMatch(/required/i);
  });
});

describe("P08 + P12 — ReviewDialog overall-rating validation and dialog sizing", () => {
  test("overall rating 7: aria-invalid + hint, Save draft and Submit blocked; dialog keeps sm:max-w-2xl without max-h-[85vh]", async () => {
    setTenantPermissions(["performance:write"]);
    const { container } = render(<ReviewDialog review={review} onClose={() => {}} />, { wrapper: makeWrapper() });
    const content = container.ownerDocument.querySelector('[data-slot="dialog-content"]');
    expect(content?.className).toContain("sm:max-w-2xl");
    expect(content?.className).not.toContain("max-h-[85vh]");

    const overall = screen.getByLabelText(/Overall rating/);
    fireEvent.change(overall, { target: { value: "7" } });
    await waitFor(() => expect(overall.getAttribute("aria-invalid")).toBe("true"));
    expect(document.getElementById(overall.getAttribute("aria-describedby") ?? "")?.textContent).toMatch(/between 1 and 5/i);
    expect((screen.getByRole("button", { name: "Save draft" }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole("button", { name: "Submit review" }) as HTMLButtonElement).disabled).toBe(true);

    fireEvent.change(overall, { target: { value: "4" } });
    await waitFor(() => expect((screen.getByRole("button", { name: "Save draft" }) as HTMLButtonElement).disabled).toBe(false));
  });
});

describe("P12 — CreateGoalDialog keeps sm:max-w-lg without max-h-[85vh]", () => {
  test("dialog content has no redundant max-h override (base DialogContent provides it)", () => {
    const { container } = render(<CreateGoalDialog open onOpenChange={() => {}} defaultQuarter="2026-Q4" canAssign={false} />, { wrapper: makeWrapper() });
    const content = container.ownerDocument.querySelector('[data-slot="dialog-content"]');
    expect(content?.className).toContain("sm:max-w-lg");
    expect(content?.className).not.toContain("max-h-[85vh]");
  });
});

describe("P09 — UpdateGoalDialog rejects negative current value", () => {
  test("negative value: aria-invalid + hint, Save update disabled", async () => {
    render(<UpdateGoalDialog goal={goal} onClose={() => {}} />, { wrapper: makeWrapper() });
    const input = screen.getByLabelText(/Current value/);
    fireEvent.change(input, { target: { value: "-1" } });
    await waitFor(() => expect(input.getAttribute("aria-invalid")).toBe("true"));
    expect(document.getElementById(input.getAttribute("aria-describedby") ?? "")?.textContent).toMatch(/0 or more/i);
    expect((screen.getByRole("button", { name: "Save update" }) as HTMLButtonElement).disabled).toBe(true);
  });
});
