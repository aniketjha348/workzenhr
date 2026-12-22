import { spawnSync } from "node:child_process";
import { describe, expect, test } from "bun:test";
import { resolveSiteUrl } from "@/config/site-url";
import { buildSitemapEntries, SITEMAP_ENTRY_DEFINITIONS } from "@/modules/marketing/sitemap-entries";

function resolveSiteOrigin(raw: string | null | undefined, options: { production?: boolean } = {}): string {
  return resolveSiteUrl(raw ?? undefined, options.production ? "production" : "development");
}

const PRODUCTION = { production: true } as const;
const DEVELOPMENT = { production: false } as const;

describe("resolveSiteOrigin — production validation", () => {
  test("normalizes a bare production apex to https://workzenhr.in", () => {
    expect(resolveSiteOrigin("workzenhr.in", PRODUCTION)).toBe("https://workzenhr.in");
    expect(resolveSiteOrigin("  workzenhr.in  ", PRODUCTION)).toBe("https://workzenhr.in");
  });

  test("strips trailing slashes and normalizes scheme/host casing", () => {
    expect(resolveSiteOrigin("https://workzenhr.in/", PRODUCTION)).toBe("https://workzenhr.in");
    expect(resolveSiteOrigin("https://workzenhr.in///", PRODUCTION)).toBe("https://workzenhr.in");
    expect(resolveSiteOrigin("HTTPS://WorkZenHR.in", PRODUCTION)).toBe("https://workzenhr.in");
    // Default HTTPS port is not part of the canonical origin.
    expect(resolveSiteOrigin("https://workzenhr.in:443", PRODUCTION)).toBe("https://workzenhr.in");
  });

  test("rejects missing, empty, or whitespace-only domains in production", () => {
    for (const value of [undefined, null, "", "   "]) {
      expect(() => resolveSiteOrigin(value, PRODUCTION)).toThrow(
        /the value is required in production/,
      );
    }
  });

  test("rejects non-HTTPS, paths, query strings, fragments, credentials, and ports", () => {
    const invalid = [
      "http://workzenhr.in",
      "ftp://workzenhr.in",
      "https://workzenhr.in/path",
      "https://workzenhr.in/path/",
      "https://workzenhr.in/?ref=1",
      "https://workzenhr.in/#top",
      "https://user:pass@workzenhr.in",
      "https://workzenhr.in:8443",
      "not a domain",
      "workzenhr",
      "-workzenhr.in",
    ];
    for (const value of invalid) {
      expect(() => resolveSiteOrigin(value, PRODUCTION)).toThrow(
        /Invalid NEXT_PUBLIC_BASE_DOMAIN/,
      );
    }
  });

  test("rejects loopback, .example, and malformed hostnames in production", () => {
    const invalid = [
      "localhost",
      "localhost:3000",
      "http://localhost:3000",
      "https://127.0.0.1",
      "https://[::1]",
      "workzenhr.example",
      "http://localhost:3000",
      "https://app.workzenhr.example",
      "https://workzenhr..in",
      "https://.workzenhr.in",
    ];
    for (const value of invalid) {
      expect(() => resolveSiteOrigin(value, PRODUCTION)).toThrow(
        /Invalid NEXT_PUBLIC_BASE_DOMAIN/,
      );
    }
  });
});

describe("resolveSiteOrigin — non-production dev behavior", () => {
  test("falls back to localhost only when unset outside production", () => {
    expect(resolveSiteOrigin(undefined, DEVELOPMENT)).toBe("http://localhost:3000");
    expect(resolveSiteOrigin("", DEVELOPMENT)).toBe("http://localhost:3000");
  });

  test("normalizes local and public dev domains", () => {
    expect(resolveSiteOrigin("localhost:3000", DEVELOPMENT)).toBe("http://localhost:3000");
    expect(resolveSiteOrigin("http://localhost:3000/", DEVELOPMENT)).toBe(
      "http://localhost:3000",
    );
    expect(resolveSiteOrigin("workzenhr.in", DEVELOPMENT)).toBe("https://workzenhr.in");
    expect(resolveSiteOrigin("https://workzenhr.in/", DEVELOPMENT)).toBe(
      "https://workzenhr.in",
    );
  });
});

function runProductionProbe(script: string, domain: string | undefined) {
  return spawnSync(process.execPath, ["-e", script], {
    cwd: process.cwd(),
    env: {
      ...process.env,
      NODE_ENV: "production",
      NEXT_PUBLIC_SITE_ORIGIN: domain ?? "",
      ...(domain === undefined
        ? { NEXT_PUBLIC_BASE_DOMAIN: "" }
        : { NEXT_PUBLIC_BASE_DOMAIN: domain }),
    },
    encoding: "utf8",
    timeout: 20_000,
  });
}

describe("production config module (actual module evaluation)", () => {
  test("evaluating config/app.ts in production requires NEXT_PUBLIC_BASE_DOMAIN", () => {
    const result = runProductionProbe(
      'import("./src/config/app.ts").then((m) => console.log(m.SITE_URL));',
      undefined,
    );
    expect(result.status).not.toBe(0);
    expect(`${result.stdout}\n${result.stderr}`).toContain(
      "the value is required in production",
    );
  });

  test("evaluating config/app.ts in production rejects invalid origins", () => {
    for (const bad of ["http://localhost:3000", "http://workzenhr.in", "https://workzenhr.in/app"]) {
      const result = runProductionProbe(
        'import("./src/config/app.ts").then((m) => console.log(m.SITE_URL));',
        bad,
      );
      expect(result.status).not.toBe(0);
      expect(`${result.stdout}\n${result.stderr}`).toContain(
        "Invalid NEXT_PUBLIC_BASE_DOMAIN",
      );
    }
  });

  test("production metadata, JSON-LD, robots and sitemap all use https://workzenhr.in", () => {
    const script = `
      (async () => {
        const cfg = await import("./src/config/app.ts");
        const brand = await import("./src/modules/marketing/brand-entity.ts");
        const robots = await import("./src/app/robots.ts");
        const sitemap = await import("./src/modules/marketing/sitemap-entries.ts");
        console.log(JSON.stringify({
          siteUrl: cfg.SITE_URL,
          organization: brand.organizationJsonLd(),
          about: brand.brandWebPageJsonLd({
            path: "/about",
            name: "About WorkZen HR",
            description: "desc",
            type: "AboutPage",
          }),
          contact: brand.brandWebPageJsonLd({
            path: "/contact",
            name: "Contact WorkZen HR",
            description: "desc",
            type: "ContactPage",
          }),
          robots: robots.default(),
          sitemap: sitemap.buildSitemapEntries(cfg.SITE_URL, new Date("2026-01-01T00:00:00Z")),
        }));
      })().catch((err) => {
        console.error(err);
        process.exit(1);
      });
    `;
    const result = runProductionProbe(script, "workzenhr.in");
    expect(result.status, result.stderr).toBe(0);
    const parsed = JSON.parse(result.stdout.trim()) as {
      siteUrl: string;
      organization: Record<string, unknown>;
      about: Record<string, unknown>;
      contact: Record<string, unknown>;
      robots: {
        sitemap: string;
        host: string;
        rules: Array<{ allow: string[]; disallow: string[] }>;
      };
      sitemap: Array<{ url: string }>;
    };

    const ORIGIN = "https://workzenhr.in";
    expect(parsed.siteUrl).toBe(ORIGIN);
    expect(parsed.organization).toMatchObject({
      "@id": `${ORIGIN}/#org`,
      url: ORIGIN,
      logo: `${ORIGIN}/icon-512.png`,
    });
    for (const page of [parsed.about, parsed.contact]) {
      expect(page.url).toMatch(new RegExp(`^${ORIGIN}/(about|contact)$`));
      expect(page["@id"]).toBe(`${String(page.url)}#page`);
      expect(page.about).toEqual({ "@id": `${ORIGIN}/#org` });
      expect(page.isPartOf).toEqual({ "@id": `${ORIGIN}/#website` });
      expect(page.publisher).toEqual({ "@id": `${ORIGIN}/#org` });
    }
    expect(parsed.robots.sitemap).toBe(`${ORIGIN}/sitemap.xml`);
    expect(parsed.robots.host).toBe(ORIGIN);
    for (const rule of parsed.robots.rules) {
      expect(rule.allow).toEqual([
        "/",
        "/hrms-software",
        "/payroll-software-india",
        "/pricing",
        "/free-hrms-software-india",
        "/biometric-attendance-software",
        "/employee-self-service-software",
        "/payroll-software-for-small-business-india",
        "/leave-management-software",
        "/hrms-for-small-business-india",
        "/guides",
      ]);
      expect(rule.disallow).toContain("/api/");
      expect(rule.disallow).toContain("/app");
      expect(rule.disallow).toContain("/admin");
      // Public noindex SPA routes must stay crawlable so Google can read the
      // noindex directive served by /spa (robots.txt disallow would hide it).
      for (const publicNoindexPath of ["/login", "/signup", "/resources"]) {
        expect(rule.disallow).not.toContain(publicNoindexPath);
      }
      expect(rule.disallow).not.toContain("/guides");
    }

    expect(parsed.sitemap.length).toBe(SITEMAP_ENTRY_DEFINITIONS.length);
    for (const entry of parsed.sitemap) {
      expect(entry.url === ORIGIN || entry.url.startsWith(`${ORIGIN}/`)).toBe(true);
    }
    expect(parsed.sitemap.map((entry) => entry.url)).toEqual([
      ORIGIN,
      `${ORIGIN}/hrms-software`,
      `${ORIGIN}/payroll-software-india`,
      `${ORIGIN}/pricing`,
      `${ORIGIN}/free-hrms-software-india`,
      `${ORIGIN}/biometric-attendance-software`,
      `${ORIGIN}/employee-self-service-software`,
      `${ORIGIN}/payroll-software-for-small-business-india`,
      `${ORIGIN}/leave-management-software`,
      `${ORIGIN}/hrms-for-small-business-india`,
      `${ORIGIN}/guides`,
      `${ORIGIN}/guides/hrms-vs-spreadsheets-indian-companies`,
      `${ORIGIN}/guides/choosing-hrms-10-100-employees`,
      `${ORIGIN}/guides/biometric-attendance-integration-guide`,
      `${ORIGIN}/guides/monthly-indian-payroll-processing-checklist`,
      `${ORIGIN}/guides/pf-esi-professional-tax-tds-explained`,
      `${ORIGIN}/guides/hrms-pricing-total-cost-calculator`,
      `${ORIGIN}/compare`,
      `${ORIGIN}/compare/keka`,
      `${ORIGIN}/compare/greythr`,
      `${ORIGIN}/compare/hrone`,
      `${ORIGIN}/compare/rippling`,
      `${ORIGIN}/compare/frappe-hr`,
      `${ORIGIN}/about`,
      `${ORIGIN}/contact`,
      `${ORIGIN}/evidence`,
      `${ORIGIN}/privacy`,
      `${ORIGIN}/terms`,
      `${ORIGIN}/security`,
      `${ORIGIN}/dpa`,
    ]);
    expect(JSON.stringify(parsed)).not.toContain("workzenhr.example");
  });
});

describe("buildSitemapEntries", () => {
  test("only emits unique, intended public marketing/legal paths under the production origin", () => {
    const entries = buildSitemapEntries("https://workzenhr.in", new Date("2026-01-01T00:00:00Z"));
    const paths = entries.map((entry) => new URL(entry.url).pathname);
    expect(new Set(paths).size).toBe(paths.length);
    for (const path of paths) {
      if (path !== "/") expect(path).not.toMatch(/\/$/);
      expect(path).not.toMatch(/\/(api|app|admin|login|signup|spa)(\/|$)/);
      expect(path).not.toMatch(/\/(demo|careers)(\/|$)/);
    }
    expect(paths).toContain("/");
  });
});
