import { describe, expect, it } from "bun:test";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { claimStage, claimTimeline, type ClaimTimelineSource } from "./expense-timeline";

const claim = (over: Partial<ClaimTimelineSource>): ClaimTimelineSource => ({
  status: "SUBMITTED",
  createdAt: "2026-12-01T09:00:00Z",
  submittedAt: "2026-12-02T09:00:00Z",
  decidedAt: null,
  reimbursedAt: null,
  includeInPayroll: false,
  payrollMonth: null,
  approverEmail: null,
  reviewNote: null,
  ...over,
});

const states = (c: ClaimTimelineSource) =>
  Object.fromEntries(claimTimeline(c).map((step) => [step.key, step.state]));

describe("claimTimeline", () => {
  it("starts a draft at the submit step with everything else upcoming", () => {
    const result = states(claim({ status: "DRAFT", submittedAt: null }));
    expect(result).toEqual({
      submitted: "current",
      approved: "upcoming",
      finance: "upcoming",
      paid: "upcoming",
    });
  });

  it("marks submission and the pending approval", () => {
    const steps = claimTimeline(claim({}));
    expect(steps[0].state).toBe("done");
    expect(steps[0].at).toBe("2026-12-02T09:00:00Z");
    expect(steps[1].state).toBe("current");
    expect(steps[2].state).toBe("upcoming");
  });

  it("falls back to createdAt when the entry timestamp is absent", () => {
    expect(claimTimeline(claim({ submittedAt: null }))[0].at).toBe("2026-12-01T09:00:00Z");
  });

  it("moves to finance review once approved", () => {
    const result = states(claim({ status: "APPROVED", decidedAt: "2026-12-03T09:00:00Z" }));
    expect(result.submitted).toBe("done");
    expect(result.approved).toBe("done");
    expect(result.finance).toBe("current");
    expect(result.paid).toBe("upcoming");
  });

  it("shows the payroll month on the finance step when included in payroll", () => {
    const steps = claimTimeline(claim({
      status: "APPROVED",
      decidedAt: "2026-12-03T09:00:00Z",
      includeInPayroll: true,
      payrollMonth: "2027-01",
    }));
    expect(steps[2].state).toBe("done");
    expect(steps[2].detail).toContain("2027-01");
  });

  it("shows the rejected branch with the reviewer's note", () => {
    const steps = claimTimeline(claim({
      status: "REJECTED",
      decidedAt: "2026-12-03T09:00:00Z",
      approverEmail: "mgr@example.com",
      reviewNote: "missing receipt",
    }));
    expect(steps[1].state).toBe("rejected");
    expect(steps[1].label).toBe("Rejected");
    expect(steps[1].detail).toContain("missing receipt");
    expect(steps[2].state).toBe("upcoming");
  });

  it("completes every step once paid", () => {
    const steps = claimTimeline(claim({
      status: "REIMBURSED",
      decidedAt: "2026-12-03T09:00:00Z",
      reimbursedAt: "2026-12-05T09:00:00Z",
      includeInPayroll: true,
      payrollMonth: "2027-01",
    }));
    expect(steps.map((s) => s.state)).toEqual(["done", "done", "done", "done"]);
    expect(steps[3].label).toBe("Paid via payroll");
    expect(steps[3].at).toBe("2026-12-05T09:00:00Z");
  });
});

describe("claimStage", () => {
  it("summarises each status for the row", () => {
    expect(claimStage(claim({ status: "DRAFT" })).label).toBe("Draft");
    expect(claimStage(claim({ status: "SUBMITTED" })).label).toBe("Awaiting approval");
    expect(claimStage(claim({ status: "APPROVED" })).label).toBe("Finance review");
    expect(claimStage(claim({ status: "APPROVED", includeInPayroll: true, payrollMonth: "2027-01" })).label)
      .toBe("Payroll 2027-01");
    expect(claimStage(claim({ status: "REJECTED" })).state).toBe("rejected");
    expect(claimStage(claim({ status: "REIMBURSED" })).label).toBe("Paid");
    expect(claimStage(claim({ status: "REIMBURSED", includeInPayroll: true })).label).toBe("Paid via payroll");
  });
});

// Keep the DTO shape honest: the timeline source is a subset of the wire DTO.
const _typecheck: ExpenseClaimDTO["status"] = claim({}).status;
void _typecheck;
