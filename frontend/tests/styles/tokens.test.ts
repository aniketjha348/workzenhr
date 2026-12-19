import { describe, expect, test } from "bun:test";
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

// This file lives in frontend/tests/styles/, so two levels up is frontend/.
const frontendRoot = join(fileURLToPath(new URL(".", import.meta.url)), "..", "..");
const tokensPath = join(frontendRoot, "src", "styles", "tokens.css");
const globalsPath = join(frontendRoot, "src", "app", "globals.css");

const tokensCss = existsSync(tokensPath) ? readFileSync(tokensPath, "utf-8") : "";
const globalsCss = existsSync(globalsPath) ? readFileSync(globalsPath, "utf-8") : "";
const combinedCss = `${tokensCss}\n${globalsCss}`;

// A token counts as defined only by a line-anchored definition
// (`--token:` at line start, optional indent), not by a substring mention:
// bare includes() would let `--color-success-foreground` satisfy
// `--color-success`, and the line anchor stops `--color-surface-raised:`
// satisfying `--surface-raised` and mid-line comment examples (e.g. the
// tokens.css header's `--color-primary: var(--primary)`) satisfying anything.
const escapeRegExp = (value: string) => value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
const definesToken = (css: string, token: string) =>
  new RegExp(`^[ \\t]*${escapeRegExp(token)}\\s*:`, "m").test(css);

// Verbatim required-token list from the A1 plan (Step 1). Per ledger ruling P2,
// tokens are asserted in tokens.css ∪ globals.css combined: :root defines
// `--primary` etc. and `@theme inline` maps `--color-primary: var(--primary)`.
const required = [
  "--color-primary",
  "--color-primary-foreground",
  "--color-accent",
  "--color-accent-foreground",
  "--color-success",
  "--color-success-subtle",
  "--color-warning",
  "--color-warning-subtle",
  "--color-danger",
  "--color-danger-subtle",
  "--color-info",
  "--color-info-subtle",
  "--color-background",
  "--color-canvas",
  "--color-foreground",
  "--color-card",
  "--color-border",
  "--color-muted",
  "--color-muted-foreground",
  "--surface-raised",
  "--surface-sunken",
  "--shadow-card",
  "--shadow-modal",
  "--text-display",
  "--text-title",
  "--text-body",
  "--text-sm",
  "--text-xs",
  "--text-2xs",
  "--text-mono",
  "--font-sans",
  "--font-mono",
  "--radius-sm",
  "--radius-md",
  "--radius-lg",
  "--radius-xl",
];

describe("design tokens (A1)", () => {
  test("tokens.css exists and globals.css imports it", () => {
    expect(existsSync(tokensPath)).toBe(true);
    expect(globalsCss).toContain("styles/tokens.css");
  });

  test("tokens.css holds the :root/.dark custom-property definitions", () => {
    // Line-anchored block openers: the header comment mentioning `:root`/`.dark`
    // must not be able to satisfy residence if the definitions were deleted.
    expect(/^:root\s*\{/m.test(tokensCss)).toBe(true);
    expect(/^\.dark\s*\{/m.test(tokensCss)).toBe(true);
    expect(definesToken(tokensCss, "--primary")).toBe(true);
    expect(definesToken(tokensCss, "--background")).toBe(true);
  });

  test("all required tokens defined in tokens.css + globals.css combined", () => {
    const missing = required.filter((token) => !definesToken(combinedCss, token));
    expect(missing).toEqual([]);
  });

  test("@theme inline maps colour/shadow aliases used by utilities", () => {
    const themeInline = globalsCss.match(/@theme inline\s*\{([\s\S]*?)\n\}/)?.[1] ?? "";
    expect(themeInline).not.toBe("");
    // Full mappings, RHS included: a wrong target such as
    // `--color-primary: var(--background)` must fail, not just a missing LHS.
    const mappings = [
      /--color-primary:\s*var\(--primary\)/,
      /--color-accent:\s*var\(--accent\)/,
      /--shadow-card:\s*var\(--shadow-card-raw\)/,
      /--shadow-modal:\s*var\(--shadow-modal-raw\)/,
      /--color-brand-panel:\s*var\(--brand-panel\)/,
      /--color-brand-panel-foreground:\s*var\(--brand-panel-foreground\)/,
    ];
    for (const mapping of mappings) {
      expect(mapping.test(themeInline)).toBe(true);
    }
  });

  test("warning token is deliberately darker in light mode and bright in dark mode", () => {
    expect(tokensCss).toContain("--warning: oklch(0.55 0.14 72)");
    expect(tokensCss).toContain("--warning: oklch(0.8 0.14 82)");
  });

  test("motion durations, easing and layer aliases are defined", () => {
    for (const token of [
      "--motion-duration-fast",
      "--motion-duration-standard",
      "--motion-duration-slow",
      "--motion-ease-standard",
      "--layer-sticky",
      "--layer-navigation",
      "--layer-overlay",
      "--layer-modal",
      "--layer-toast",
      "--layer-system",
    ]) {
      expect(definesToken(tokensCss, token)).toBe(true);
    }
  });

  test("--text-mono carries a line-height companion token", () => {
    expect(definesToken(combinedCss, "--text-mono--line-height")).toBe(true);
  });

  test("G-01: constant-dark --brand-panel pair defined in tokens.css :root", () => {
    expect(definesToken(tokensCss, "--brand-panel")).toBe(true);
    expect(definesToken(tokensCss, "--brand-panel-foreground")).toBe(true);
  });
});
