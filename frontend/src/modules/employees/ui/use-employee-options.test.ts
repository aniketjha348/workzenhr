import { describe, expect, it } from "bun:test";
import {
  EMPLOYEE_OPTIONS_MAX,
  clampEmployeeOptionsLimit,
  employeeOptionsPath,
  employeeOptionsQueryKey,
} from "./use-employee-options";

describe("clampEmployeeOptionsLimit", () => {
  it("defaults to the backend cap so large tenants are not silently cut", () => {
    expect(clampEmployeeOptionsLimit()).toBe(EMPLOYEE_OPTIONS_MAX);
    expect(EMPLOYEE_OPTIONS_MAX).toBe(500);
  });

  it("never exceeds the cap and never drops below one", () => {
    expect(clampEmployeeOptionsLimit(1000)).toBe(500);
    expect(clampEmployeeOptionsLimit(0)).toBe(1);
    expect(clampEmployeeOptionsLimit(-5)).toBe(1);
    expect(clampEmployeeOptionsLimit(120)).toBe(120);
  });
});

describe("employeeOptionsPath", () => {
  it("carries server-side search and status", () => {
    const path = employeeOptionsPath({ search: "asha rao", status: "ACTIVE" });
    expect(path).toContain("limit=500");
    expect(path).toContain("status=ACTIVE");
    expect(path).toContain("search=asha+rao");
  });

  it("omits empty filters and clamps an oversized limit", () => {
    const path = employeeOptionsPath({ search: "", limit: 9999 });
    expect(path).toBe("/api/v1/tenant/employees/options?limit=500");
  });
});

describe("employeeOptionsQueryKey", () => {
  it("distinguishes search terms and shares the stable prefix", () => {
    const all = employeeOptionsQueryKey();
    const searched = employeeOptionsQueryKey({ search: "asha" });
    expect(all[0]).toBe("tm");
    expect(searched).not.toEqual(all);
    expect(employeeOptionsQueryKey({ search: "asha" })).toEqual(searched);
  });
});
