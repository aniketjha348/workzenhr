import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { LEGAL_DOCUMENTS, LEGAL_ROUTES } from "@/modules/marketing/legal-content";
import { LegalDocumentView } from "@/modules/marketing/ui/LegalDocumentView";
import { SPA_CORE_SEGMENTS } from "@/shared/constants/spa-routes";

describe("server-rendered legal pages", () => {
  test("renders complete no-JS HTML for every legal document", () => {
    for (const route of LEGAL_ROUTES) {
      const html = renderToStaticMarkup(<LegalDocumentView doc={route.key} />);
      expect(html).toContain(`<h1`);
      expect(html).toContain(LEGAL_DOCUMENTS[route.key].title);
      expect(html).toContain(`href="${route.path}"`);
      expect(html).toContain("mailto:support@workzenhr.in");
      expect(html).toContain('href="/"');
    }
  });

  test("legal URLs are dedicated app routes, not SPA rewrites", () => {
    for (const route of LEGAL_ROUTES) {
      expect((SPA_CORE_SEGMENTS as readonly string[]).includes(route.key)).toBe(false);
    }
    expect((SPA_CORE_SEGMENTS as readonly string[]).includes("signup")).toBe(true);
    expect((SPA_CORE_SEGMENTS as readonly string[]).includes("demo")).toBe(true);
  });

  test("template placeholders are gone from published legal content", () => {
    const published = JSON.stringify(LEGAL_DOCUMENTS);
    expect(published).not.toContain("[CITY]");
    expect(published).not.toContain("@workzenhr.example");
  });
});
