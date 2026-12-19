import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, test } from "bun:test";
import { GUIDES } from "@/modules/marketing/content/guides";
import {
  findLandingPage,
  LANDING_PAGES,
} from "@/modules/marketing/content/landing-pages";
import { buildSitemapEntries } from "@/modules/marketing/sitemap-entries";

const FRONTEND_ROOT = path.resolve(import.meta.dir, "../..");

function source(relativePath: string): string {
  return readFileSync(path.join(FRONTEND_ROOT, relativePath), "utf8");
}

describe("search-intent landing pages (#132)", () => {
  test("six distinct landing pages exist with unique metadata, content and routes", () => {
    expect(LANDING_PAGES).toHaveLength(6);
    const slugs = new Set(LANDING_PAGES.map((page) => page.slug));
    const titles = new Set(LANDING_PAGES.map((page) => page.metaTitle));
    const descriptions = new Set(LANDING_PAGES.map((page) => page.metaDescription));
    expect(slugs.size).toBe(6);
    expect(titles.size).toBe(6);
    expect(descriptions.size).toBe(6);

    for (const page of LANDING_PAGES) {
      expect(existsSync(path.join(FRONTEND_ROOT, `src/app/${page.slug}/page.tsx`)), page.slug).toBe(
        true,
      );
      expect(findLandingPage(page.slug)).toEqual(page);
      expect(page.h1.length).toBeGreaterThan(20);
      expect(page.intro.length).toBeGreaterThan(60);
      expect(page.sections.length).toBeGreaterThanOrEqual(3);
      expect(page.faqs.length).toBeGreaterThanOrEqual(3);
      expect(page.related.length).toBeGreaterThanOrEqual(2);

      // Every landing page must have substantive body content, not only a hero.
      const wordCount =
        `${page.intro} ${page.introParagraphs.join(" ")} ` +
        page.sections
          .map((section) => {
            const items = (section.items ?? [])
              .map((item) => `${item.title} ${item.desc}`)
              .join(" ");
            const steps = (section.steps ?? [])
              .map((step) => `${step.title} ${step.desc}`)
              .join(" ");
            return `${section.intro ?? ""} ${(section.paragraphs ?? []).join(" ")} ${items} ${steps}`;
          })
          .join(" ");
      expect(wordCount.trim().split(/\s+/).length, page.slug).toBeGreaterThan(250);

      // Internal links must point at indexable, canonical paths.
      for (const link of page.related) {
        expect(link.href.startsWith("/"), `${page.slug} -> ${link.href}`).toBe(true);
        expect(link.href).not.toMatch(/^\/(api|app|admin|login|signup|resources)(\/|$)/);
      }
    }
  });

  test("landing page source emits breadcrumb, FAQ and WebPage structured data", () => {
    const view = source("src/modules/marketing/ui/landing/LandingPageView.tsx");
    expect(view).toContain("brandWebPageJsonLd");
    expect(view).toContain("BreadcrumbJsonLd");
    expect(view).toContain("FaqJsonLd");
    expect(view).toContain("FaqList");
  });
});

describe("guides architecture (#132)", () => {
  test("six distinct guides exist with server routes and original body content", () => {
    expect(GUIDES).toHaveLength(6);
    const slugs = new Set(GUIDES.map((guide) => guide.slug));
    const titles = new Set(GUIDES.map((guide) => guide.metaTitle));
    const descriptions = new Set(GUIDES.map((guide) => guide.metaDescription));
    expect(slugs.size).toBe(6);
    expect(titles.size).toBe(6);
    expect(descriptions.size).toBe(6);

    for (const guide of GUIDES) {
      expect(guide.sections.length).toBeGreaterThanOrEqual(3);
      expect(guide.faqs.length).toBeGreaterThanOrEqual(1);
      expect(guide.related.length).toBeGreaterThanOrEqual(2);
      const words = guide.sections
        .flatMap((section) => [
          section.heading,
          ...section.blocks.flatMap((block) =>
            block.type === "list" ? block.items : [block.text],
          ),
        ])
        .join(" ")
        .trim()
        .split(/\s+/).length;
      expect(words, guide.slug).toBeGreaterThan(250);
      expect(guide.published).toMatch(/^\d{4}-\d{2}-\d{2}$/);
      expect(guide.updated >= guide.published).toBe(true);
    }
  });

  test("guides route, metadata and Article JSON-LD are wired", () => {
    const route = source("src/app/guides/[slug]/page.tsx");
    expect(route).toContain("generateStaticParams");
    expect(route).toContain("generateMetadata");
    expect(route).toContain("notFound()");
    expect(route).toContain("alternates: { canonical: `/guides/${guide.slug}` }");

    const index = source("src/app/guides/page.tsx");
    expect(index).toContain('alternates: { canonical: "/guides" }');
    expect(index).toContain("openGraph:");

    const views = source("src/modules/marketing/ui/landing/GuideViews.tsx");
    expect(views).toContain('"@type": "Article"');
    expect(views).toContain("datePublished: guide.published");
    expect(views).toContain("dateModified: guide.updated");
    expect(views).toContain("author: { \"@id\": BRAND.orgId, name: \"WorkZen HR editorial team\" }");
    expect(views).toContain("BreadcrumbJsonLd");
    expect(views).toContain("FaqJsonLd");
  });

  test("sitemap lastmod uses content revision dates, not build time", () => {
    const entries = buildSitemapEntries("https://workzenhr.in");
    expect(entries.length).toBeGreaterThan(0);
    for (const entry of entries) {
      expect(entry.lastModified).toBeInstanceOf(Date);
    }
    const guideEntries = entries.filter((entry) => entry.url.includes("/guides/"));
    for (const guide of GUIDES) {
      const entry = guideEntries.find((item) => item.url.endsWith(`/guides/${guide.slug}`));
      expect(new Date(entry?.lastModified ?? "").toISOString().slice(0, 10)).toBe(guide.updated);
    }
  });

  test("sitemap includes every public landing page and guide, but never private/SPA paths", () => {
    const paths = buildSitemapEntries("https://workzenhr.in").map(
      (entry) => new URL(entry.url).pathname,
    );
    for (const page of LANDING_PAGES) expect(paths).toContain(`/${page.slug}`);
    expect(paths).toContain("/guides");
    for (const guide of GUIDES) expect(paths).toContain(`/guides/${guide.slug}`);
    for (const path of paths) {
      expect(path).not.toMatch(/^\/(resources|demo|careers|login|signup|app|admin)(\/|$)/);
    }
    // /resources remains the SPA FAQ anchor; editorial content is under /guides.
    expect(paths).not.toContain("/resources");
  });
});

describe("structured-data guardrails (#132)", () => {
  test("marketing source does not fabricate ratings, reviews, awards or testimonials markup", () => {
    const files = [
      "src/modules/marketing/brand-entity.ts",
      "src/modules/marketing/content/landing-pages.ts",
      "src/modules/marketing/content/guides.ts",
      "src/modules/marketing/ui/landing/LandingPageView.tsx",
      "src/modules/marketing/ui/landing/GuideViews.tsx",
      "src/modules/marketing/ui/landing/LandingSections.tsx",
    ];
    for (const file of files) {
      const content = source(file);
      expect(content, file).not.toContain("aggregateRating");
      expect(content, file).not.toContain("reviewCount");
      expect(content, file).not.toContain('"@type": "Review"');
      expect(content, file).not.toContain('"@type": "Award"');
    }
  });
});
