// Pure theme derivation for multi-tenant branding (Task A7).
//
// Location: `src/lib/theming/` is the plan-prescribed home for the theme
// engine (plan Task A7 file list). The legacy colour math stays untouched
// in `src/shared/utils/brand-color.ts` (`brandOnLight`/`brandOnDark`/
// `parseHex`/RGB `contrastRatio`) because LoginPage, PayslipModal and
// BrandingSection already consume it; this module builds on it instead of
// duplicating the WCAG stepping loops.
//
// Two serializations of the same derivation:
// - `deriveThemeColors` returns OKLCH strings (the token colour space).
// - `computeCSSVariables` returns the hex strings `brandOnLight`/
//   `brandOnDark` already produced for BrandTheme, so existing
//   `--brand-primary`/`--brand-primary-dark` consumers (tokens.css
//   fallbacks) see byte-identical values for primary-only themes.
// Both share the internal hex derivation below.
//
// Rounding fix (extension, legacy exports unchanged): brand-color's loops
// test contrast on unrounded float RGB, then round to hex. For a few
// colours (verified by scan: #44eecc light, #4466aa dark) the returned
// hex lands marginally below 4.5:1. The internal derivation re-checks the
// rounded hex and takes one more step only when it actually fails AA, so
// the A7 guarantee ("meets WCAG AA") holds for the returned value.
//
// Accent: derived exactly like primary into --brand-accent /
// --brand-accent-dark. These are intentionally NOT wired into the
// `--accent` surface token in tokens.css: `--accent` is a subtle hover
// surface paired with `--accent-foreground`, and pointing it at a
// saturated AA brand colour would break that pairing. Wiring (with a
// suitable foreground) is a G1 branding-UI decision; no tenant wire type
// carries an accent colour yet, and BrandTheme's accent prop is optional.

import {
  brandOnDark,
  brandOnLight,
  contrastRatio as rgbContrastRatio,
  parseHex,
} from "@/shared/utils/brand-color";

type Rgb = { r: number; g: number; b: number };

const WHITE: Rgb = { r: 255, g: 255, b: 255 };
// Same near-black surface brandOnDark targets in brand-color.ts.
const NEAR_BLACK: Rgb = { r: 11, g: 11, b: 11 };
const AA_MIN = 4.5;

export interface DerivedThemeColors {
  /** Variant that carries white text on light surfaces (OKLCH). */
  light: string;
  /** Variant that reads on dark/near-black surfaces (OKLCH). */
  dark: string;
}

export interface TenantThemeInput {
  /** Brand primary colour as hex (3- or 6-digit, `#` optional). */
  primary?: string | null;
  /** Optional brand accent colour as hex, derived like the primary. */
  accent?: string | null;
  /**
   * Extra CSS variables passed through verbatim. Applied first, so
   * derived brand variables win on collision and the AA guarantee for
   * `--brand-*` keys cannot be overridden through this escape hatch.
   */
  cssVariables?: Record<string, string>;
}

export type TenantTheme = TenantThemeInput;

const toHex = (c: Rgb) =>
  `#${[c.r, c.g, c.b].map((v) => Math.round(v).toString(16).padStart(2, "0")).join("")}`;

/**
 * Re-check a rounded hex colour against its surface and step once more
 * (same 0.92 darken / 0.12 lighten increments as brand-color) only if
 * rounding left it below AA. Colours that already pass return unchanged.
 */
function ensureOnWhite(rgb: Rgb): string {
  let current = rgb;
  for (let i = 0; i < 100 && rgbContrastRatio(current, WHITE) < AA_MIN; i++) {
    current = { r: current.r * 0.92, g: current.g * 0.92, b: current.b * 0.92 };
  }
  return toHex(current);
}

function ensureOnNearBlack(rgb: Rgb): string {
  let current = rgb;
  for (let i = 0; i < 100 && rgbContrastRatio(current, NEAR_BLACK) < AA_MIN; i++) {
    current = {
      r: current.r + (255 - current.r) * 0.12,
      g: current.g + (255 - current.g) * 0.12,
      b: current.b + (255 - current.b) * 0.12,
    };
  }
  return toHex(current);
}

function deriveHexColors(hex: string): { light: string; dark: string } | null {
  const lightHex = brandOnLight(hex);
  const darkHex = brandOnDark(hex);
  if (!lightHex || !darkHex) return null;
  const lightRgb = parseHex(lightHex);
  const darkRgb = parseHex(darkHex);
  if (!lightRgb || !darkRgb) return null;
  return { light: ensureOnWhite(lightRgb), dark: ensureOnNearBlack(darkRgb) };
}

const linearize = (v: number) => {
  const s = v / 255;
  return s <= 0.04045 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
};

const round6 = (n: number) => Number(n.toFixed(6)).toString();

/** sRGB hex -> `oklch(L C H)` (Ottosson matrices), 6-decimal precision. */
function hexToOklch(hex: string): string | null {
  const rgb = parseHex(hex);
  if (!rgb) return null;
  const r = linearize(rgb.r);
  const g = linearize(rgb.g);
  const b = linearize(rgb.b);
  const l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b;
  const m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b;
  const s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b;
  const [lRoot, mRoot, sRoot] = [l ** (1 / 3), m ** (1 / 3), s ** (1 / 3)];
  const L = 0.2104542553 * lRoot + 0.793617785 * mRoot - 0.0040720468 * sRoot;
  const a = 1.9779984951 * lRoot - 2.428592205 * mRoot + 0.4505937099 * sRoot;
  const bAxis = 0.0259040371 * lRoot + 0.7827717662 * mRoot - 0.808675766 * sRoot;
  const C = Math.hypot(a, bAxis);
  const H = ((Math.atan2(bAxis, a) * (180 / Math.PI)) % 360 + 360) % 360;
  return `oklch(${round6(L)} ${round6(C)} ${Number(round6(H)) % 360})`;
}

/**
 * Derive AA-safe light/dark variants of a brand colour as OKLCH strings:
 * `light` carries white text at >= 4.5:1 on white, `dark` reads at
 * >= 4.5:1 on black / the near-black dark surface. Returns null for
 * unparseable input (mirrors brand-color's null contract) so callers can
 * fall back to token defaults instead of throwing during render.
 */
export function deriveThemeColors(hex: string): DerivedThemeColors | null {
  const derived = deriveHexColors(hex);
  if (!derived) return null;
  const light = hexToOklch(derived.light);
  const dark = hexToOklch(derived.dark);
  if (!light || !dark) return null;
  return { light, dark };
}

/**
 * WCAG contrast ratio between two hex colours (3- or 6-digit, `#`
 * optional): 21 for black/white, 1 for identical colours. Returns null
 * when either input is not a parseable hex colour.
 */
export function contrastRatio(hexA: string, hexB: string): number | null {
  const a = parseHex(hexA);
  const b = parseHex(hexB);
  if (!a || !b) return null;
  return rgbContrastRatio(a, b);
}

/**
 * CSS custom properties for a tenant theme. Primary yields
 * `--brand-primary` / `--brand-primary-dark`; accent, when supplied and
 * valid, additionally yields `--brand-accent` / `--brand-accent-dark`.
 * Invalid or missing colours simply contribute no variables, leaving
 * tokens.css fallbacks in effect. Deliberately does not set
 * `--color-primary`/`--color-ring`/`--sidebar-primary`: tokens.css
 * already wires those to the brand vars per theme (:root uses
 * `--brand-primary`, `.dark` uses `--brand-primary-dark`), and an
 * inline light-variant alias would pin the wrong variant in dark mode.
 */
export function computeCSSVariables(theme: TenantThemeInput): Record<string, string> {
  const vars: Record<string, string> = { ...(theme.cssVariables ?? {}) };
  const apply = (lightName: string, darkName: string, value: string | null | undefined) => {
    if (!value) return;
    const derived = deriveHexColors(value);
    if (!derived) return;
    vars[lightName] = derived.light;
    vars[darkName] = derived.dark;
  };
  apply("--brand-primary", "--brand-primary-dark", theme.primary);
  apply("--brand-accent", "--brand-accent-dark", theme.accent);
  return vars;
}
