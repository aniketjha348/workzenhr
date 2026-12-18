import { describe, expect, it } from "bun:test";
import {
  flattenRecruitmentPages,
  nextRecruitmentPage,
  recruitmentTotal,
} from "./recruitment-pagination";

const page = (n: number, pageSize: number, total: number, rows: string[] = []) => ({
  rows,
  total,
  page: n,
  pageSize,
});

describe("nextRecruitmentPage", () => {
  it("advances while loaded rows are fewer than the total", () => {
    expect(nextRecruitmentPage(page(1, 50, 120))).toBe(2);
    expect(nextRecruitmentPage(page(2, 50, 120))).toBe(3);
  });

  it("stops on the last page and for empty results", () => {
    expect(nextRecruitmentPage(page(3, 50, 120))).toBeUndefined();
    expect(nextRecruitmentPage(page(1, 50, 50))).toBeUndefined();
    expect(nextRecruitmentPage(page(1, 50, 0))).toBeUndefined();
    expect(nextRecruitmentPage(undefined)).toBeUndefined();
  });

  it("never advances without a positive page size", () => {
    expect(nextRecruitmentPage(page(1, 0, 100))).toBeUndefined();
  });
});

describe("flattenRecruitmentPages", () => {
  it("keeps page order", () => {
    const pages = [page(1, 2, 4, ["a", "b"]), page(2, 2, 4, ["c", "d"])];
    expect(flattenRecruitmentPages(pages)).toEqual(["a", "b", "c", "d"]);
  });

  it("is empty before the first page", () => {
    expect(flattenRecruitmentPages(undefined)).toEqual([]);
  });
});

describe("recruitmentTotal", () => {
  it("reads the authorized total from the first page", () => {
    expect(recruitmentTotal([page(1, 50, 120), page(2, 50, 120)])).toBe(120);
    expect(recruitmentTotal(undefined)).toBe(0);
  });
});
