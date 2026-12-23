import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";

// WCAG 2.2 AA contrast guard for the semantic status pairs in tokens.css.
// Status text is used as small text on both neutral and -subtle surfaces, so
// each pair must clear 4.5:1 (normal text). Values are read from the real
// stylesheet, not duplicated here, so a token tweak that regresses contrast
// fails this test instead of shipping.

const css = readFileSync(join(import.meta.dir, "../../src/styles/tokens.css"), "utf8");

function declarations(selector: string): Record<string, string> {
  const pattern = new RegExp(`^${selector}\\s*\\{([\\s\\S]*?)\\n\\}`, "m");
  const body = css.match(pattern)?.[1] ?? "";
  const vars: Record<string, string> = {};
  for (const match of body.matchAll(/^\s*(--[\w-]+)\s*:\s*([^;]+);/gm)) {
    vars[match[1]] = match[2].trim();
  }
  return vars;
}

const light = declarations(":root");
const dark = declarations("\\.dark");

/** Resolves a token to a raw value, following simple `var(--token)` aliases. */
function resolve(vars: Record<string, string>, name: string, depth = 0): string {
  const raw = vars[name];
  if (raw === undefined) throw new Error(`token ${name} is not defined`);
  const alias = raw.match(/^var\((--[\w-]+)\)$/);
  if (!alias) return raw;
  if (depth > 5) throw new Error(`token alias cycle at ${name}`);
  return resolve(vars, alias[1], depth + 1);
}

function hex(vars: Record<string, string>, name: string): string {
  const value = resolve(vars, name);
  const match = value.match(/#([0-9a-f]{6})\b/i);
  if (!match) throw new Error(`token ${name} (${value}) is not a hex colour`);
  return match[1];
}

function luminance(color: string): number {
  const channels = [0, 2, 4].map((offset) => {
    const value = parseInt(color.slice(offset, offset + 2), 16) / 255;
    return value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
}

function contrast(vars: Record<string, string>, fg: string, bg: string): number {
  const a = luminance(hex(vars, fg));
  const b = luminance(hex(vars, bg));
  const [high, low] = a > b ? [a, b] : [b, a];
  return (high + 0.05) / (low + 0.05);
}

const AA_NORMAL = 4.5;

const PAIRS: Array<[string, string]> = [
  ["--success", "--success-subtle"],
  ["--success", "--card"],
  ["--info", "--info-subtle"],
  ["--info", "--card"],
  ["--danger", "--danger-subtle"],
  ["--danger", "--card"],
  ["--destructive", "--card"],
  ["--muted-foreground", "--muted"],
];

// --warning-foreground is the light-mode text; dark surfaces use --warning
// itself (see alert.tsx), whose oklch value this hex parser cannot read.
const LIGHT_ONLY_PAIRS: Array<[string, string]> = [
  ["--warning-foreground", "--warning-subtle"],
];

describe("semantic status contrast (WCAG AA)", () => {
  for (const [fg, bg] of [...PAIRS, ...LIGHT_ONLY_PAIRS]) {
    test(`light: ${fg} on ${bg}`, () => {
      expect(contrast(light, fg, bg)).toBeGreaterThanOrEqual(AA_NORMAL);
    });
  }

  for (const [fg, bg] of PAIRS) {
    test(`dark: ${fg} on ${bg}`, () => {
      expect(contrast(dark, fg, bg)).toBeGreaterThanOrEqual(AA_NORMAL);
    });
  }
});
