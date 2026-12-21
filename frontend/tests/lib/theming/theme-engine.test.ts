import { describe, expect, test } from "bun:test";
import { createElement } from "react";
import { render } from "@testing-library/react";

import {
  brandOnDark,
  brandOnLight,
  contrastRatio as rgbContrastRatio,
  parseHex,
} from "@/shared/utils/brand-color";
import { DEFAULT_BRAND_COLORS } from "@/shared/constants/app-constants";
import {
  computeCSSVariables,
  contrastRatio,
  deriveThemeColors,
} from "@/lib/theming/color-derivation";
import { BrandTheme } from "@/modules/tenant-workspace/ui/BrandTheme";

// Independent OKLCH -> sRGB hex conversion (test-side inverse of the
// implementation's forward conversion, using the standard Ottosson
// matrices) so the WCAG assertions below do not just re-run the code
// under test.
function oklchToHex(value: string): string {
  const match = /^oklch\(\s*([\d.]+)\s+([\d.]+)\s+([\d.]+)(?:deg)?\s*\)$/.exec(value.trim());
  if (!match) throw new Error(`not an oklch() colour: ${value}`);
  const L = Number(match[1]);
  const C = Number(match[2]);
  const hueRad = (Number(match[3]) * Math.PI) / 180;
  const a = C * Math.cos(hueRad);
  const b = C * Math.sin(hueRad);
  const l = L + 0.3963377774 * a + 0.2158037573 * b;
  const m = L - 0.1055613458 * a - 0.0638541728 * b;
  const s = L - 0.0894841775 * a - 1.291485548 * b;
  const [l3, m3, s3] = [l ** 3, m ** 3, s ** 3];
  const linear = [
    4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
    -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
    -0.0041960863 * l3 - 0.7034186147 * m3 + 1.707614701 * s3,
  ];
  const encode = (c: number) => {
    const clamped = Math.min(1, Math.max(0, c));
    const srgb = clamped <= 0.0031308 ? 12.92 * clamped : 1.055 * clamped ** (1 / 2.4) - 0.055;
    return Math.round(Math.min(1, Math.max(0, srgb)) * 255)
      .toString(16)
      .padStart(2, "0");
  };
  return `#${linear.map(encode).join("")}`;
}

const SAMPLES = [
  "#1E40AF",
  "#059669",
  ...DEFAULT_BRAND_COLORS,
  "#ffffff",
  "#000000",
  "#ff0000",
  "#ffff00",
  "#123456",
  "#abcdef",
];

describe("contrastRatio (hex)", () => {
  test("black/white is 21:1", () => {
    expect(contrastRatio("#000000", "#ffffff")).toBeCloseTo(21, 6);
    expect(contrastRatio("#ffffff", "#000000")).toBeCloseTo(21, 6);
  });

  test("identical colours are 1:1 (case/format-insensitive)", () => {
    expect(contrastRatio("#1E40AF", "#1e40af")).toBe(1);
    expect(contrastRatio("#0f8", "#00ff88")).toBe(1);
  });

  test("known AA boundary pair: #767676 on white is ~4.54:1", () => {
    const ratio = contrastRatio("#767676", "#ffffff");
    expect(ratio).not.toBeNull();
    expect(ratio!).toBeGreaterThan(4.5);
    expect(ratio!).toBeLessThan(4.6);
  });

  test("agrees with the existing RGB contrastRatio in brand-color.ts", () => {
    const pairs: Array<[string, string]> = [
      ["#1e40af", "#ffffff"],
      ["#059669", "#0b0b0b"],
      ["#ca8a04", "#123456"],
    ];
    for (const [a, b] of pairs) {
      expect(contrastRatio(a, b)).toBeCloseTo(
        rgbContrastRatio(parseHex(a)!, parseHex(b)!),
        10,
      );
    }
  });

  test("invalid hex returns null instead of throwing", () => {
    expect(contrastRatio("#gggggg", "#ffffff")).toBeNull();
    expect(contrastRatio("", "#ffffff")).toBeNull();
    expect(contrastRatio("#12345", "#ffffff")).toBeNull();
    expect(contrastRatio("red", "#000000")).toBeNull();
  });
});

describe("deriveThemeColors", () => {
  test("returns OKLCH strings for light/dark", () => {
    const result = deriveThemeColors("#1E40AF");
    expect(result).not.toBeNull();
    const pattern = /^oklch\(\s*\d+(?:\.\d+)?\s+\d+(?:\.\d+)?\s+\d+(?:\.\d+)?\s*\)$/;
    expect(pattern.test(result!.light)).toBe(true);
    expect(pattern.test(result!.dark)).toBe(true);
  });

  test("light variant meets WCAG AA on white, dark variant on black, for sample brand colours", () => {
    for (const hex of SAMPLES) {
      const result = deriveThemeColors(hex);
      expect(result).not.toBeNull();
      const lightRatio = contrastRatio(oklchToHex(result!.light), "#ffffff");
      const darkRatio = contrastRatio(oklchToHex(result!.dark), "#000000");
      expect(lightRatio).not.toBeNull();
      expect(darkRatio).not.toBeNull();
      expect(lightRatio!).toBeGreaterThanOrEqual(4.5);
      expect(darkRatio!).toBeGreaterThanOrEqual(4.5);
    }
  });

  test("dark variant also meets AA on the near-black surface brand-color targets (#0b0b0b)", () => {
    for (const hex of SAMPLES) {
      const result = deriveThemeColors(hex)!;
      const darkRatio = contrastRatio(oklchToHex(result.dark), "#0b0b0b");
      expect(darkRatio!).toBeGreaterThanOrEqual(4.5);
    }
  });

  test("float->hex rounding edge: source fix makes returned legacy hex AA-safe", () => {
    // Fixed at source in brand-color.ts (fix round 1): brandOnLight now
    // re-checks the rounded hex, so #44eecc no longer returns the old
    // sub-AA #268572 (4.487:1). Source-level regressions live in
    // tests/shared/utils/brand-color.test.ts; here we assert the derived
    // OKLCH variants inherit the same guarantee.
    expect(rgbContrastRatio(parseHex(brandOnLight("#44eecc")!)!, { r: 255, g: 255, b: 255 })).toBeGreaterThanOrEqual(4.5);
    const result = deriveThemeColors("#44eecc")!;
    expect(contrastRatio(oklchToHex(result.light), "#ffffff")!).toBeGreaterThanOrEqual(4.5);
    // Same edge on the dark side: brandOnDark("#4466aa") formerly #5a78b4 (4.480:1 on #0b0b0b).
    expect(rgbContrastRatio(parseHex(brandOnDark("#4466aa")!)!, { r: 11, g: 11, b: 11 })).toBeGreaterThanOrEqual(4.5);
    const darkResult = deriveThemeColors("#4466aa")!;
    expect(contrastRatio(oklchToHex(darkResult.dark), "#0b0b0b")!).toBeGreaterThanOrEqual(4.5);
  });

  test("accepts 3-digit, #-less and uppercase hex deterministically", () => {
    expect(deriveThemeColors("#0F8")).not.toBeNull();
    expect(deriveThemeColors("1e40af")).toEqual(deriveThemeColors("#1E40AF"));
    expect(deriveThemeColors("#1e40af")).toEqual(deriveThemeColors("#1E40AF"));
  });

  test("invalid input returns null", () => {
    for (const bad of ["", "   ", "not-a-color", "#12345", "#gggggg", "#1234567"]) {
      expect(deriveThemeColors(bad)).toBeNull();
    }
  });
});

describe("computeCSSVariables", () => {
  test("primary-only themes are unchanged from legacy BrandTheme (characterization)", () => {
    // Legacy BrandTheme set --brand-primary = brandOnLight(color) and
    // --brand-primary-dark = brandOnDark(color), as hex. For every
    // sample where the legacy hex already meets AA, the new engine
    // must produce byte-identical values.
    for (const hex of SAMPLES) {
      const vars = computeCSSVariables({ primary: hex });
      expect(vars["--brand-primary"]).toBe(brandOnLight(hex)!);
      expect(vars["--brand-primary-dark"]).toBe(brandOnDark(hex)!);
      // Text-safe variant is derived at the stronger 5.2:1 target.
      expect(vars["--brand-primary-strong"]).toBe(brandOnLight(hex, 5.2)!);
      expect(vars["--brand-primary-dark-strong"]).toBe(brandOnDark(hex, 5.2)!);
    }
  });

  test("accent, when supplied, is derived the same way as primary", () => {
    const vars = computeCSSVariables({ primary: "#1E40AF", accent: "#D97706" });
    expect(vars["--brand-primary"]).toBe(brandOnLight("#1E40AF")!);
    expect(vars["--brand-primary-dark"]).toBe(brandOnDark("#1E40AF")!);
    expect(vars["--brand-accent"]).toBe(brandOnLight("#D97706")!);
    expect(vars["--brand-accent-dark"]).toBe(brandOnDark("#D97706")!);
  });

  test("accent-only theme derives only the accent variables", () => {
    const vars = computeCSSVariables({ accent: "#D97706" });
    expect(Object.keys(vars).sort()).toEqual(["--brand-accent", "--brand-accent-dark"]);
  });

  test("missing/invalid colours produce no variables (caller falls back to tokens.css defaults)", () => {
    expect(computeCSSVariables({})).toEqual({});
    expect(computeCSSVariables({ primary: null, accent: undefined })).toEqual({});
    expect(computeCSSVariables({ primary: "not-a-color" })).toEqual({});
    // Invalid accent is ignored without losing a valid primary.
    const vars = computeCSSVariables({ primary: "#1E40AF", accent: "bogus" });
    expect(vars["--brand-primary"]).toBe(brandOnLight("#1E40AF")!);
    expect(vars["--brand-accent"]).toBeUndefined();
  });

  test("does not pin --color-primary/--color-ring/--sidebar-primary (tokens.css already wires those per-theme)", () => {
    // tokens.css: --primary/--ring/--sidebar-primary use
    // --brand-primary in :root and --brand-primary-dark in .dark.
    // Setting --color-* inline to the light variant would pin it in
    // dark mode too.
    const vars = computeCSSVariables({ primary: "#1E40AF", accent: "#D97706" });
    expect(vars["--color-primary"]).toBeUndefined();
    expect(vars["--color-ring"]).toBeUndefined();
    expect(vars["--sidebar-primary"]).toBeUndefined();
    expect(vars["--color-accent"]).toBeUndefined();
  });

  test("cssVariables pass through, but derived brand values win on collision", () => {
    const vars = computeCSSVariables({
      primary: "#1E40AF",
      cssVariables: { "--brand-primary": "#000000", "--custom-tenant-var": "42px" },
    });
    expect(vars["--brand-primary"]).toBe(brandOnLight("#1E40AF")!);
    expect(vars["--custom-tenant-var"]).toBe("42px");
  });
});

describe("BrandTheme (DOM)", () => {
  const root = () => document.documentElement;

  test("primary-only: sets legacy brand variables and cleans up on unmount", () => {
    const { unmount } = render(createElement(BrandTheme, { color: "#1E40AF" }));
    expect(root().style.getPropertyValue("--brand-primary")).toBe(brandOnLight("#1E40AF")!);
    expect(root().style.getPropertyValue("--brand-primary-dark")).toBe(brandOnDark("#1E40AF")!);
    unmount();
    expect(root().style.getPropertyValue("--brand-primary")).toBe("");
    expect(root().style.getPropertyValue("--brand-primary-dark")).toBe("");
  });

  test("accent: sets accent variables alongside primary and cleans all up", () => {
    const { unmount } = render(
      createElement(BrandTheme, { color: "#1E40AF", accent: "#D97706" }),
    );
    expect(root().style.getPropertyValue("--brand-accent")).toBe(brandOnLight("#D97706")!);
    expect(root().style.getPropertyValue("--brand-accent-dark")).toBe(brandOnDark("#D97706")!);
    unmount();
    expect(root().style.getPropertyValue("--brand-accent")).toBe("");
    expect(root().style.getPropertyValue("--brand-accent-dark")).toBe("");
  });

  test("cleanup restores a previously set inline value", () => {
    root().style.setProperty("--brand-primary", "#111111");
    const { unmount } = render(createElement(BrandTheme, { color: "#1E40AF" }));
    expect(root().style.getPropertyValue("--brand-primary")).toBe(brandOnLight("#1E40AF")!);
    unmount();
    expect(root().style.getPropertyValue("--brand-primary")).toBe("#111111");
    root().style.removeProperty("--brand-primary");
  });

  test("no colour: sets nothing", () => {
    const { unmount } = render(createElement(BrandTheme, { color: null }));
    expect(root().style.getPropertyValue("--brand-primary")).toBe("");
    unmount();
  });
});
