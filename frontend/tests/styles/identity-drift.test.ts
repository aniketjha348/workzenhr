import { describe, expect, test } from "bun:test";
import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import { fileURLToPath } from "node:url";

// Identity-drift guard: the marketing and auth surfaces must carry the ERP
// identity through semantic tokens (primary/success/warning/danger/…), never
// through raw Tailwind palette hues. A hard-coded hue ignores light/dark,
// tenant branding and the user's appearance theme, which is exactly the drift
// this test was added to stop.
//
// Not covered on purpose: printable documents (letters, invoices) keep a
// fixed paper palette, and categorical palettes (leave types) are data, not
// identity.
const frontendRoot = join(fileURLToPath(new URL(".", import.meta.url)), "..", "..");
const guardedDirs = [
  join(frontendRoot, "src", "modules", "marketing"),
  join(frontendRoot, "src", "modules", "auth"),
];

const RAW_PALETTE =
  /(?:bg|text|border|ring|fill|stroke|from|to|via|shadow|accent|outline|decoration|divide)-(?:slate|gray|zinc|neutral|stone|red|orange|amber|yellow|lime|green|emerald|teal|cyan|sky|blue|indigo|violet|purple|fuchsia|pink|rose)-\d+/g;

function sourceFiles(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = join(dir, entry.name);
    if (entry.isDirectory()) return sourceFiles(full);
    return /\.(tsx?|css)$/.test(entry.name) ? [full] : [];
  });
}

describe("ERP identity drift", () => {
  test("marketing and auth surfaces use semantic tokens, not raw palette hues", () => {
    const offenders = guardedDirs.flatMap((dir) =>
      sourceFiles(dir).flatMap((file) => {
        const hits = readFileSync(file, "utf-8").match(RAW_PALETTE) ?? [];
        return hits.map((hit) => `${relative(frontendRoot, file)}: ${hit}`);
      })
    );
    expect(offenders).toEqual([]);
  });
});
