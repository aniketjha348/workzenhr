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
    expect(tokensCss).toContain(":root");
    expect(tokensCss).toContain(".dark");
    expect(tokensCss).toContain("--primary");
    expect(tokensCss).toContain("--background");
  });

  test("all required tokens defined in tokens.css + globals.css combined", () => {
    const missing = required.filter((token) => !combinedCss.includes(token));
    expect(missing).toEqual([]);
  });

  test("@theme inline maps colour/shadow aliases used by utilities", () => {
    const themeInline = globalsCss.match(/@theme inline\s*\{([\s\S]*?)\n\}/)?.[1] ?? "";
    expect(themeInline).not.toBe("");
    for (const alias of ["--color-primary:", "--color-accent:", "--shadow-card:", "--shadow-modal:"]) {
      expect(themeInline).toContain(alias);
    }
  });

  test("--text-mono carries a line-height companion token", () => {
    expect(combinedCss).toContain("--text-mono--line-height");
  });
});
