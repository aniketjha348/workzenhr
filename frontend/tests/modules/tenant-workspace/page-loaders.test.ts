import { describe, expect, test } from "bun:test";
import { pageKeyForPath, preloadPage } from "@/modules/tenant-workspace/ui/page-loaders";

describe("workspace page-loader routing", () => {
  test("maps sidebar sections to their loader key", () => {
    expect(pageKeyForPath("/app/dashboard")).toBe("dashboard");
    expect(pageKeyForPath("/app/employees")).toBe("employees");
    expect(pageKeyForPath("/app/settings")).toBe("settings");
    expect(pageKeyForPath("/app/account")).toBe("account");
    expect(pageKeyForPath("/app/approvals")).toBe("approvals");
  });

  test("employee detail path resolves to the detail loader, not the list", () => {
    expect(pageKeyForPath("/app/employees/5e38a44c-bdb0-4f64-9e77-61632d527076")).toBe("employeeDetail");
  });

  test("unknown or out-of-scope paths return null and preload is a safe no-op", () => {
    expect(pageKeyForPath("/app")).toBeNull();
    expect(pageKeyForPath("/")).toBeNull();
    expect(pageKeyForPath("/app/unknown-section")).toBeNull();
    expect(() => preloadPage("/app/unknown-section")).not.toThrow();
    expect(() => preloadPage("/")).not.toThrow();
  });
});
