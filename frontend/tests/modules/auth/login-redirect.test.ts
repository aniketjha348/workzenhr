import { describe, expect, test } from "bun:test";

import { safeNextPath } from "@/modules/auth/services/login-redirect.client";

describe("safeNextPath", () => {
  test("accepts same-origin relative paths with queries", () => {
    expect(safeNextPath("/employees/42?tab=documents")).toBe("/employees/42?tab=documents");
    expect(safeNextPath("/payroll")).toBe("/payroll");
  });

  test("rejects empty, absolute, protocol-relative and backslash targets", () => {
    expect(safeNextPath(null)).toBeNull();
    expect(safeNextPath("")).toBeNull();
    expect(safeNextPath("https://evil.example/steal")).toBeNull();
    expect(safeNextPath("//evil.example/steal")).toBeNull();
    expect(safeNextPath("/\\evil.example")).toBeNull();
    expect(safeNextPath("employees")).toBeNull();
  });

  test("rejects login pages so a session expiry cannot loop back to login", () => {
    expect(safeNextPath("/login")).toBeNull();
    expect(safeNextPath("/login?reason=expired")).toBeNull();
    expect(safeNextPath("/admin/login")).toBeNull();
    expect(safeNextPath("/admin/login?next=%2Fadmin%2Fdashboard")).toBeNull();
  });

  test("trims surrounding whitespace", () => {
    expect(safeNextPath("  /employees  ")).toBe("/employees");
  });
});
