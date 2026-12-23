import { describe, expect, test } from "bun:test";

import { LANDING_PAGES } from "@/modules/marketing/content/landing-pages";

// The root layout composes page titles through `title.template` ("%s — WorkZen HR").
// A page title that already carries the brand renders as "... - WorkZen HR - WorkZen HR",
// which is what /biometric-attendance-software and three sibling pages did before.
const BRAND_SUFFIX = /\bWorkZen HR\s*$/;

describe("page titles compose with the root title template", () => {
  test("no landing-page metaTitle already ends with the brand suffix", () => {
    for (const page of LANDING_PAGES) {
      expect(page.metaTitle, page.slug).not.toMatch(BRAND_SUFFIX);
    }
  });
});
