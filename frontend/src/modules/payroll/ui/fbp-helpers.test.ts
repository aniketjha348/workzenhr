import { describe, expect, test } from "bun:test";
import { normalizeFbpList } from "./fbp-helpers";

describe("normalizeFbpList", () => {
  test("bare array passthrough (backend ApiResponse<List> unwrapped)", () => {
    const rows = [{ id: "1" }, { id: "2" }];
    expect(normalizeFbpList(rows)).toEqual(rows);
    expect(normalizeFbpList([])).toEqual([]);
  });

  test("{rows} tolerance", () => {
    const rows = [{ id: "1" }];
    expect(normalizeFbpList({ rows })).toEqual(rows);
    expect(normalizeFbpList({ rows: [] })).toEqual([]);
  });

  test("null and undefined become []", () => {
    expect(normalizeFbpList(null)).toEqual([]);
    expect(normalizeFbpList(undefined)).toEqual([]);
  });

  test("garbage becomes []", () => {
    expect(normalizeFbpList("nope")).toEqual([]);
    expect(normalizeFbpList(42)).toEqual([]);
    expect(normalizeFbpList({})).toEqual([]);
    expect(normalizeFbpList({ rows: "nope" })).toEqual([]);
    expect(normalizeFbpList({ data: [{ id: "1" }] })).toEqual([]);
  });
});
