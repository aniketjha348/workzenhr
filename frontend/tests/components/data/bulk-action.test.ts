import { describe, expect, test } from "bun:test";

import { bulkOutcomeMessage, runBulk } from "@/components/shared/BulkActionBar";

// Issue #47: bulk actions must survive partial failures and report per row.

describe("runBulk", () => {
  test("collects per-row outcomes and never stops on a failure", async () => {
    const items = [
      { id: "1", name: "A" },
      { id: "2", name: "B" },
      { id: "3", name: "C" },
    ];
    const outcome = await runBulk(
      items,
      async (item) => {
        if (item.id === "2") throw new Error("chain broken");
        if (item.id === "3") return { pendingApproval: true };
        return {};
      },
      (item) => item.name
    );

    expect(outcome.total).toBe(3);
    expect(outcome.done).toBe(1);
    expect(outcome.moved).toBe(1);
    expect(outcome.failed).toEqual([{ name: "B", message: "chain broken" }]);
  });

  test("an empty selection resolves to an empty outcome", async () => {
    const outcome = await runBulk([], async () => undefined, String);
    expect(outcome).toEqual({ total: 0, done: 0, moved: 0, failed: [] });
  });
});

describe("bulkOutcomeMessage", () => {
  test("names up to three failures and counts the rest", () => {
    const message = bulkOutcomeMessage("approved", {
      total: 6,
      done: 2,
      moved: 0,
      failed: [
        { name: "A", message: "x" },
        { name: "B", message: "y" },
        { name: "C", message: "z" },
        { name: "D", message: "w" },
      ],
    });

    expect(message).toContain("2 approved");
    expect(message).toContain("4 failed:");
    expect(message).toContain("A (x)");
    expect(message).toContain("C (z)");
    expect(message).toContain("+1 more");
    expect(message).not.toContain("D (w)");
  });

  test("a clean run reads as a single sentence", () => {
    expect(
      bulkOutcomeMessage("rejected", { total: 3, done: 2, moved: 1, failed: [] })
    ).toBe("2 rejected, 1 moved to the next approval level.");
  });
});
