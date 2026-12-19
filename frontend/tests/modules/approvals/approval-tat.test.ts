import { describe, expect, test } from "bun:test";

import { tatFor, tatTitle } from "@/modules/approvals/services/approval-tat";

const NOW = new Date("2026-12-18T12:00:00Z");

describe("approval TAT", () => {
  test("classifies fresh, due-soon and overdue steps", () => {
    const fresh = tatFor("2026-12-18T09:00:00Z", NOW);
    expect(fresh?.state).toBe("ON_TRACK");
    expect(fresh?.hours).toBe(3);
    expect(fresh?.label).toBe("3h");

    const dueSoon = tatFor("2026-12-17T10:00:00Z", NOW);
    expect(dueSoon?.state).toBe("DUE_SOON");
    expect(dueSoon?.hours).toBe(26);

    const overdue = tatFor("2026-12-15T08:00:00Z", NOW);
    expect(overdue?.state).toBe("OVERDUE");
    expect(overdue?.label).toBe("3d 4h");
  });

  test("boundary hours belong to the stricter state", () => {
    expect(tatFor("2026-12-17T12:00:00Z", NOW)?.state).toBe("DUE_SOON"); // exactly 24h
    expect(tatFor("2026-12-16T12:00:00Z", NOW)?.state).toBe("OVERDUE"); // exactly 48h
  });

  test("missing or invalid timestamps produce no badge", () => {
    expect(tatFor(null, NOW)).toBeNull();
    expect(tatFor("not-a-date", NOW)).toBeNull();
  });

  test("a clock skew never reports negative waiting time", () => {
    const info = tatFor("2026-12-18T13:00:00Z", NOW);
    expect(info?.hours).toBe(0);
    expect(info?.state).toBe("ON_TRACK");
  });

  test("titles explain the due state", () => {
    expect(tatTitle({ state: "OVERDUE", hours: 50, label: "2d 2h" })).toContain("Overdue");
    expect(tatTitle({ state: "DUE_SOON", hours: 30, label: "1d 6h" })).toContain("Due soon");
    expect(tatTitle({ state: "ON_TRACK", hours: 2, label: "2h" })).toContain("On track");
  });
});
