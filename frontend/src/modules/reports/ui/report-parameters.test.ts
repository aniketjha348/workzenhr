import { describe, expect, test } from "bun:test";
import type { CustomReportResult, ReportParams } from "../services/reports-api";
import { reportQueryString, withQuery } from "../services/reports-api";
import {
  canExportResult,
  clampLimit,
  definitionSummary,
  emptyRequest,
  exportBlockedReason,
  isDateParam,
  requestFromSaved,
  savedReportDeepLink,
  shareRoleLabel,
} from "./report-parameters";

const PARAMS: ReportParams = {
  from: "2026-01-01",
  to: "2026-01-31",
  year: "2026",
  departmentId: "dept-1",
  locationId: "loc-1",
  employmentType: "FULL_TIME",
};

function result(overrides: Partial<CustomReportResult> = {}): CustomReportResult {
  return {
    columns: [],
    rows: [],
    totalRows: 0,
    grouped: false,
    suppressedGroups: 0,
    privacyNotice: null,
    truncated: false,
    ...overrides,
  };
}

describe("isDateParam", () => {
  test("accepts real calendar dates only", () => {
    expect(isDateParam("2026-01-31")).toBe(true);
    expect(isDateParam("2024-02-29")).toBe(true);
  });

  test("rejects impossible or malformed dates", () => {
    expect(isDateParam("2026-02-30")).toBe(false);
    expect(isDateParam("2026-13-01")).toBe(false);
    expect(isDateParam("2026-1-1")).toBe(false);
    expect(isDateParam("")).toBe(false);
  });
});

describe("reportQueryString", () => {
  test("only serializes parameters the report declares", () => {
    expect(reportQueryString(PARAMS, ["population"]))
      .toBe("departmentId=dept-1&locationId=loc-1&employmentType=FULL_TIME");
    expect(reportQueryString(PARAMS, ["period"])).toBe("from=2026-01-01&to=2026-01-31");
    expect(reportQueryString(PARAMS, ["year"])).toBe("year=2026");
    expect(reportQueryString(PARAMS, [])).toBe("");
  });

  test("skips empty values and composes all supported keys", () => {
    const qs = reportQueryString(
      { ...PARAMS, departmentId: "", locationId: "" },
      ["period", "year", "population"],
    );
    const search = new URLSearchParams(qs);
    expect(search.get("from")).toBe("2026-01-01");
    expect(search.get("year")).toBe("2026");
    expect(search.get("employmentType")).toBe("FULL_TIME");
    expect(search.has("departmentId")).toBe(false);
  });
});

describe("withQuery", () => {
  test("joins with ? or & and never leaves a dangling ?", () => {
    expect(withQuery("/api/x", "")).toBe("/api/x");
    expect(withQuery("/api/x", "a=1")).toBe("/api/x?a=1");
    expect(withQuery("/api/x?format=csv", "a=1")).toBe("/api/x?format=csv&a=1");
  });
});

describe("clampLimit", () => {
  test("clamps into 1..maxRows and defaults non-numbers", () => {
    expect(clampLimit(0, 5000)).toBe(1);
    expect(clampLimit(999_999, 5000)).toBe(5000);
    expect(clampLimit(Number.NaN, 5000)).toBe(500);
  });
});

describe("export contract", () => {
  test("a complete result can be exported", () => {
    expect(canExportResult(result())).toBe(true);
    expect(exportBlockedReason(result())).toBeNull();
  });

  test("a truncated result cannot be exported", () => {
    const truncated = result({ truncated: true });
    expect(canExportResult(truncated)).toBe(false);
    expect(exportBlockedReason(truncated)).toContain("narrow the filters");
  });

  test("nothing ran yet", () => {
    expect(canExportResult(null)).toBe(false);
    expect(exportBlockedReason(undefined)).toBe("Run the report first.");
  });
});

describe("definitions", () => {
  test("emptyRequest starts blank for one entity", () => {
    expect(emptyRequest("EMPLOYEE")).toEqual({
      entity: "EMPLOYEE",
      columns: [],
      filters: [],
      groupBy: null,
      aggregate: null,
      aggregateField: null,
      limit: null,
    });
  });

  test("requestFromSaved keeps the stored definition", () => {
    const request = requestFromSaved({
      entity: "LEAVE_REQUEST",
      columns: ["employeeName"],
      filters: [{ field: "status", operator: "EQ", value: "APPROVED", valueTo: null }],
      groupBy: null,
      aggregate: null,
      aggregateField: null,
      limit: 100,
    });
    expect(request.entity).toBe("LEAVE_REQUEST");
    expect(request.filters).toHaveLength(1);
    expect(request.limit).toBe(100);
  });

  test("definitionSummary names grouping, filters and entity", () => {
    expect(definitionSummary(null)).toBe("Definition unavailable");
    expect(definitionSummary({
      entity: "EMPLOYEE",
      columns: [],
      filters: [{ field: "department", operator: "EQ", value: "Pune", valueTo: null }],
      groupBy: "department",
      aggregate: "AVG",
      aggregateField: "probationMonths",
      limit: null,
    })).toBe("Grouped by department · 1 filter · EMPLOYEE");
  });
});

describe("sharing helpers", () => {
  test("shareRoleLabel maps built-in codes and falls back", () => {
    expect(shareRoleLabel("HR_MANAGER")).toBe("HR manager");
    expect(shareRoleLabel("CUSTOM")).toBe("Custom roles");
    expect(shareRoleLabel("ODD_ROLE")).toBe("ODD_ROLE");
  });

  test("savedReportDeepLink appends to an existing query", () => {
    expect(savedReportDeepLink("/app/reports", "r-1")).toBe("/app/reports?tab=saved&saved=r-1");
    expect(savedReportDeepLink("/app/reports?tab=saved", "r 1")).toBe("/app/reports?tab=saved&saved=r+1");
  });
});
