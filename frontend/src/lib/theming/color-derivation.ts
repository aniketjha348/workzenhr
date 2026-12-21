// Pure theme derivation for multi-tenant branding (Task A7).
//
// Location: `src/lib/theming/` is the plan-prescribed home for the theme
// engine (plan Task A7 file list). The colour math lives in
// `src/shared/utils/brand-color.ts` (`brandOnLight`/`brandOnDark`/
// `parseHex`/RGB `contrastRatio`), consumed by LoginPage, PayslipModal
// and BrandingSection; this module builds on it instead of duplicating
// the WCAG stepping loops.
//
// Two serializations of the same derivation:
// - `deriveThemeColors` returns OKLCH strings (the token colour space).
// - `computeCSSVariables` returns the hex strings `brandOnLight`/
//   `brandOnDark` already produced for BrandTheme, so existing
//   `--brand-primary`/`--brand-primary-dark` consumers (tokens.css
//   fallbacks) see byte-identical values for primary-only themes.
// Both share the internal hex derivation below.
//
// Rounding guarantee lives at source: brand-color's loops re-check the
// ROUNDED hex before returning, so `brandOnLight`/`brandOnDark` results
// meet AA as returned (fix round 1; regressions in
// tests/shared/utils/brand-color.test.ts). This module relies on that
// guarantee directly — the local rounded re-check helpers from the
// initial A7 commit were removed as redundant (output-identical).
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

function deriveHexColors(hex: string): { light: string; dark: string } | null {
  const light = brandOnLight(hex);
  const dark = brandOnDark(hex);
  if (!light || !dark) return null;
  return { light, dark };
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
 * `--brand-primary` / `--brand-primary-dark` and their AA-safe text variants
 * `--brand-primary-strong` / `--brand-primary-dark-strong`; accent, when
 * supplied and valid, additionally yields `--brand-accent` /
 * `--brand-accent-dark`.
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
  // Text-safe brand variant: derived at 5.2:1 (not the 4.5 fill minimum) so
  // small brand text also clears AA on the 8-10% brand tints used by chips.
  if (theme.primary) {
    const derivedPrimary = deriveHexColors(theme.primary);
    const pickFg = (bg: string) => {
      const white = contrastRatio(bg, "#ffffff") ?? 0;
      const black = contrastRatio(bg, "#0b1220") ?? 0;
      return white >= black ? "#ffffff" : "#0b1220";
    };
    if (derivedPrimary) {
      vars["--brand-primary-foreground"] = pickFg(derivedPrimary.light);
      vars["--brand-primary-dark-foreground"] = pickFg(derivedPrimary.dark);
    }
    const lightStrong = brandOnLight(theme.primary, 5.2);
    const darkStrong = brandOnDark(theme.primary, 5.2);
    if (lightStrong) vars["--brand-primary-strong"] = lightStrong;
    if (darkStrong) vars["--brand-primary-dark-strong"] = darkStrong;
  }
  apply("--brand-accent", "--brand-accent-dark", theme.accent);
  return vars;
}
