import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

import robots from "@/app/robots";
import { SPA_CORE_SEGMENTS, TENANT_SEGMENTS } from "@/shared/constants/spa-routes";

const FRONTEND_ROOT = join(fileURLToPath(new URL(".", import.meta.url)), "..", "..");

describe("robots and noindex policy", () => {
  test("public noindex routes stay crawlable so Google can read the directive", () => {
    const rules = robots().rules;
    const list = Array.isArray(rules) ? rules : [rules];
    for (const rule of list) {
      const disallow = Array.isArray(rule.disallow) ? rule.disallow : [rule.disallow ?? ""];
      for (const privatePath of ["/api/", "/app", "/admin", "/spa"]) {
        expect(disallow).toContain(privatePath);
      }
      for (const publicPath of ["/login", "/signup", "/resources", "/features", "/pricing"]) {
        expect(disallow).not.toContain(publicPath);
      }
    }
  });

  test("the /spa shell that serves public noindex routes actually emits noindex", () => {
    const spaPage = readFileSync(join(FRONTEND_ROOT, "src/app/spa/page.tsx"), "utf8");
    expect(spaPage).toContain("robots: { index: false, follow: false }");
  });

  test("SPA allowlist covers every tenant workspace section used by the sidebar", () => {
    const nav = readFileSync(
      join(FRONTEND_ROOT, "src/modules/tenant-workspace/services/navigation.ts"),
      "utf8",
    );
    const destinations = [...nav.matchAll(/to: "\/app\/([a-z-]+)"/g)].map((match) => match[1]);
    expect(destinations.length).toBeGreaterThan(10);
    const allowlist: readonly string[] = [...SPA_CORE_SEGMENTS, ...TENANT_SEGMENTS];
    for (const section of destinations) {
      expect(allowlist.includes(section), `missing SPA segment for /app/${section}`).toBe(true);
    }
    for (const section of ["feed", "surveys", "inbox"]) {
      expect(allowlist).toContain(section);
    }
  });
});
