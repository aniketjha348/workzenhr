import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, test } from "bun:test";

const FRONTEND_ROOT = path.resolve(import.meta.dir, "../..");

function walkFiles(dir: string): string[] {
  const out: string[] = [];
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === "node_modules" || entry.name === ".next") continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...walkFiles(full));
    else out.push(full);
  }
  return out;
}

function relative(file: string): string {
  return path.relative(FRONTEND_ROOT, file).replace(/\\/g, "/");
}

const INDEXABLE_PAGES: Array<{ file: string; path: string; hasOpenGraph: boolean }> = [
  { file: "src/app/page.tsx", path: "/", hasOpenGraph: true },
  { file: "src/app/hrms-software/page.tsx", path: "/hrms-software", hasOpenGraph: true },
  {
    file: "src/app/payroll-software-india/page.tsx",
    path: "/payroll-software-india",
    hasOpenGraph: true,
  },
  { file: "src/app/pricing/page.tsx", path: "/pricing", hasOpenGraph: true },
  {
    file: "src/app/free-hrms-software-india/page.tsx",
    path: "/free-hrms-software-india",
    hasOpenGraph: true,
  },
  {
    file: "src/app/biometric-attendance-software/page.tsx",
    path: "/biometric-attendance-software",
    hasOpenGraph: true,
  },
  {
    file: "src/app/employee-self-service-software/page.tsx",
    path: "/employee-self-service-software",
    hasOpenGraph: true,
  },
  {
    file: "src/app/payroll-software-for-small-business-india/page.tsx",
    path: "/payroll-software-for-small-business-india",
    hasOpenGraph: true,
  },
  {
    file: "src/app/leave-management-software/page.tsx",
    path: "/leave-management-software",
    hasOpenGraph: true,
  },
  {
    file: "src/app/hrms-for-small-business-india/page.tsx",
    path: "/hrms-for-small-business-india",
    hasOpenGraph: true,
  },
  { file: "src/app/guides/page.tsx", path: "/guides", hasOpenGraph: true },
  { file: "src/app/compare/page.tsx", path: "/compare", hasOpenGraph: true },
  { file: "src/app/about/page.tsx", path: "/about", hasOpenGraph: true },
  { file: "src/app/contact/page.tsx", path: "/contact", hasOpenGraph: true },
  { file: "src/app/evidence/page.tsx", path: "/evidence", hasOpenGraph: true },
  { file: "src/app/privacy/page.tsx", path: "/privacy", hasOpenGraph: true },
  { file: "src/app/security/page.tsx", path: "/security", hasOpenGraph: true },
  { file: "src/app/terms/page.tsx", path: "/terms", hasOpenGraph: true },
  { file: "src/app/dpa/page.tsx", path: "/dpa", hasOpenGraph: true },
];

describe("public SEO assets and source hygiene", () => {
  test("no production source or public asset references workzenhr.example", () => {
    const offenders: string[] = [];
    for (const root of [path.join(FRONTEND_ROOT, "src"), path.join(FRONTEND_ROOT, "public")]) {
      for (const file of walkFiles(root)) {
        if (readFileSync(file).includes(Buffer.from("workzenhr.example"))) {
          offenders.push(relative(file));
        }
      }
    }
    expect(offenders).toEqual([]);
  }, 20000);

  test("public/llms.txt links only point at https://workzenhr.in", () => {
    const llms = readFileSync(path.join(FRONTEND_ROOT, "public/llms.txt"), "utf8");
    expect(llms).toContain("https://workzenhr.in");
    expect(llms).not.toContain("workzenhr.example");
    expect(llms).not.toMatch(/https?:\/\/(?:localhost|127\.0\.0\.1|staging\.)/i);

    const urls = llms.match(/https?:\/\/[^\s)"'<>]+/g) ?? [];
    expect(urls.length).toBeGreaterThanOrEqual(14);
    for (const raw of urls) {
      const url = new URL(raw.replace(/[.,]+$/, ""));
      expect(url.origin).toBe("https://workzenhr.in");
    }
    for (const required of [
      "https://workzenhr.in/",
      "https://workzenhr.in/hrms-software",
      "https://workzenhr.in/payroll-software-india",
      "https://workzenhr.in/pricing",
      "https://workzenhr.in/about",
      "https://workzenhr.in/contact",
    ]) {
      expect(llms).toContain(required);
    }
  });

  test("public marketing pages contain no localhost, staging, or .example links", () => {
    const files = [
      ...walkFiles(path.join(FRONTEND_ROOT, "src/app")).filter((file) =>
        file.endsWith("page.tsx") || file.endsWith("layout.tsx"),
      ),
      ...walkFiles(path.join(FRONTEND_ROOT, "src/modules/marketing")),
    ];
    for (const file of files) {
      const content = readFileSync(file, "utf8");
      expect(content, relative(file)).not.toMatch(/workzenhr\.example/i);
      expect(content, relative(file)).not.toMatch(
        /https?:\/\/(?:localhost|127\.0\.0\.1|staging\.)/i,
      );
    }
  });

  test("every indexable marketing/legal page declares exactly one canonical path", () => {
    for (const page of INDEXABLE_PAGES) {
      const content = readFileSync(path.join(FRONTEND_ROOT, page.file), "utf8");
      const canonicals = content.match(/alternates:\s*\{\s*canonical:/g) ?? [];
      expect(canonicals.length, page.file).toBe(1);
      expect(content, page.file).toContain(`alternates: { canonical: "${page.path}" }`);
      if (page.hasOpenGraph) {
        expect(content, page.file).toContain("openGraph:");
        expect(content, page.file).toContain("SITE_URL");
        const expectedOgUrl =
          page.path === "/" ? "url: SITE_URL" : `url: \`\${SITE_URL}${page.path}\``;
        expect(content, page.file).toContain(expectedOgUrl);
        expect(content, page.file).toContain("images: [SOCIAL_IMAGE]");
      }
    }
  });

  test("metadataBase, OG/Twitter, JSON-LD, robots and sitemap derive from SITE_URL", () => {
    const layout = readFileSync(path.join(FRONTEND_ROOT, "src/app/layout.tsx"), "utf8");
    expect(layout).toContain("metadataBase: new URL(SITE_URL)");
    expect(layout).toContain("openGraph:");
    expect(layout).toContain("url: SITE_URL");
    expect(layout).toContain("images: [SOCIAL_IMAGE]");
    expect(layout).toContain("twitter:");
    expect(layout).toContain('"@id": `${SITE_URL}/#website`');
    expect(layout).toContain('"@id": `${SITE_URL}/#org`');
    expect(layout).toContain("organizationJsonLd()");

    const brand = readFileSync(
      path.join(FRONTEND_ROOT, "src/modules/marketing/brand-entity.ts"),
      "utf8",
    );
    expect(brand).toContain('import { SITE_URL } from "@/config/app"');
    expect(brand).toContain("siteUrl: SITE_URL");
    expect(brand).toContain("orgId: `${SITE_URL}/#org`");
    expect(brand).toContain("websiteId: `${SITE_URL}/#website`");

    const breadcrumb = readFileSync(
      path.join(FRONTEND_ROOT, "src/modules/marketing/ui/landing/LandingSections.tsx"),
      "utf8",
    );
    expect(breadcrumb).toContain('import { SITE_URL } from "@/config/app"');
    expect(breadcrumb).toContain("item: `${SITE_URL}${item.path}`");

    const robots = readFileSync(path.join(FRONTEND_ROOT, "src/app/robots.ts"), "utf8");
    expect(robots).toContain('sitemap: `${SITE_URL}/sitemap.xml`');
    expect(robots).toContain("host: SITE_URL");

    const sitemap = readFileSync(path.join(FRONTEND_ROOT, "src/app/sitemap.ts"), "utf8");
    expect(sitemap).toContain('import { SITE_URL } from "@/config/app"');
    expect(sitemap).toContain("buildSitemapEntries(SITE_URL");
  });
});


describe("llms.txt price consistency", () => {
  test("llms.txt prices match the frontend plan catalog fallback", () => {
    const llms = readFileSync(path.join(FRONTEND_ROOT, "public/llms.txt"), "utf8");
    const fallback = readFileSync(
      path.join(FRONTEND_ROOT, "src/modules/billing/calculators/plan-catalog-fallback.ts"),
      "utf8",
    );
    const fallbackPrices = [...fallback.matchAll(/priceMonthly: (\d+)/g)]
      .map((match) => Number(match[1]))
      .filter((price) => price > 0);
    const llmsMatch = llms.match(/Professional ₹(\d+), Business ₹(\d+), Enterprise ₹(\d+)/);
    expect(llmsMatch).not.toBeNull();
    expect([Number(llmsMatch![1]), Number(llmsMatch![2]), Number(llmsMatch![3])]).toEqual(
      fallbackPrices,
    );
  });
});
