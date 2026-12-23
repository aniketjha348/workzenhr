import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import path from "node:path";

import { COMPARISONS } from "@/modules/marketing/content/comparisons";
import {
  PRODUCT_DEFINITION,
  PRODUCT_DEFINITION_FACTS,
  softwareApplicationJsonLd,
} from "@/modules/marketing/brand-entity";

// Brand disambiguation + AEO guardrails (workzenhr.in vs other "WorkZen"
// entities). These pin the facts answer engines quote so a careless copy edit
// cannot silently drop the brand/domain signal or reintroduce developer-note
// phrasing on a public page.

const FRONTEND_SRC = path.resolve(import.meta.dir, "../../src");

function readSrc(relative: string): string {
  return readFileSync(path.join(FRONTEND_SRC, relative), "utf8");
}

describe("product definition (AEO)", () => {
  test("definition names the brand, the official domain and the audience", () => {
    expect(PRODUCT_DEFINITION).toContain("WorkZen HR (workzenhr.in)");
    expect(PRODUCT_DEFINITION).toContain("Indian HRMS");
    expect(PRODUCT_DEFINITION).toContain("small and medium businesses");
  });

  test("fact sheet carries pricing, payroll scope and language facts", () => {
    const byLabel = Object.fromEntries(PRODUCT_DEFINITION_FACTS.map((f) => [f.label, f.value]));
    expect(byLabel["Official website"]).toBe("workzenhr.in");
    expect(byLabel["Free plan"]).toContain("10 employees");
    expect(byLabel["Paid plans"]).toContain("₹149");
    expect(byLabel["Indian payroll"]).toContain("PF");
    expect(byLabel["Languages"]).toContain("Hindi");
  });

  test("home hero renders the definition sentence into the initial HTML path", () => {
    const hero = readSrc("modules/marketing/ui/sections/Hero.tsx");
    expect(hero).toContain("WorkZen HR (workzenhr.in)");
    expect(hero).toContain("free-forever plan");
  });

  test("home page renders the product facts band (both home surfaces)", () => {
    expect(readSrc("app/page.tsx")).toContain("<ProductFacts />");
    expect(readSrc("modules/marketing/ui/MarketingApp.tsx")).toContain("<ProductFacts />");
  });
});

describe("SoftwareApplication structured data", () => {
  test("carries brand identity, India scope and a verifiable feature list", () => {
    const app = softwareApplicationJsonLd();
    expect(app["@type"]).toBe("SoftwareApplication");
    expect(app.name).toBe("WorkZen HR");
    expect(app.areaServed).toEqual({ "@type": "Country", name: "India" });
    expect(app.description).toContain("workzenhr.in");
    expect(app.featureList.some((f: string) => f.includes("PF, ESI, professional tax"))).toBe(true);
    // Global entity must stay offer-free: prices live on the pricing page.
    expect(app.offers).toBeUndefined();
  });

  test("offers render only when the caller supplies live plan prices", () => {
    const withOffers = softwareApplicationJsonLd([
      { name: "Starter", price: 0, maxEmployees: 10 },
      { name: "Professional", price: 149 },
    ]);
    expect(withOffers.offers).toHaveLength(2);
    expect(withOffers.offers?.[0]).toMatchObject({ price: 0, priceCurrency: "INR" });
    expect(withOffers.offers?.[1].eligibilityRestriction).toBeUndefined();
  });
});

describe("comparison pages stay public-safe", () => {
  test("no developer-note phrasing on any comparison page source", () => {
    for (const file of [
      "modules/marketing/ui/landing/ComparisonViews.tsx",
      "modules/marketing/content/comparisons.ts",
    ]) {
      const src = readSrc(file);
      expect(src.toLowerCase()).not.toContain("repository capabilities");
      expect(src).not.toContain("Swipe horizontally");
    }
  });

  test("detail view keeps exactly one h1 and descriptive internal links", () => {
    const src = readSrc("modules/marketing/ui/landing/ComparisonViews.tsx");
    // The file holds two views (hub + detail); each renders exactly one h1.
    const h1Count = (src.match(/<h1\b/g) ?? []).length;
    expect(h1Count).toBe(2);
    const detail = src.slice(src.indexOf("export function ComparisonDetailView"));
    expect((detail.match(/<h1\b/g) ?? []).length).toBe(1);
    for (const href of ["/pricing", "/biometric-attendance-software", "/guides", "/about", "/employee-self-service-software"]) {
      expect(src).toContain(`href="${href}"`);
    }
  });

  test("every comparison keeps an India-facing h1 and updated date", () => {
    for (const page of COMPARISONS) {
      expect(page.h1).toContain("WorkZen HR");
      expect(page.updated).toMatch(/^\d{4}-\d{2}-\d{2}$/);
      expect(page.metaTitle.toLowerCase()).toContain("india");
    }
  });
});
