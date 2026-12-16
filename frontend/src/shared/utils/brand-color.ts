// Pure colour math for tenant branding. Tenants pick a brand colour freely, so
// the workspace derives two safe variants from it: one that carries white text
// (light theme) and one that reads on the dark card surface (dark theme). Without
// this, a light brand colour would ship unreadable primary buttons.

type Rgb = { r: number; g: number; b: number };

const WHITE: Rgb = { r: 255, g: 255, b: 255 };
// Matches `.dark` --card (oklch(0.196 0.009 255.5) ≈ #121519) so AA holds on
// actual dark surfaces, not only pure black.
const DARK_CARD: Rgb = { r: 18, g: 21, b: 25 };

export function parseHex(input: string): Rgb | null {
  // Brand colour is optional on the wire (a workspace may have none yet), so a
  // null/undefined/blank value must fall through to the caller's default
  // instead of throwing during render.
  if (typeof input !== "string") return null;
  const hex = input.trim().replace(/^#/, "");
  if (!hex) return null;
  if (!/^(?:[0-9a-f]{3}|[0-9a-f]{6})$/i.test(hex)) return null;
  const full = hex.length === 3 ? hex.split("").map((c) => c + c).join("") : hex;
  const n = Number.parseInt(full, 16);
  return { r: (n >> 16) & 255, g: (n >> 8) & 255, b: n & 255 };
}

const linearChannel = (v: number) => {
  const s = v / 255;
  return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
};

export function relativeLuminance(c: Rgb): number {
  return 0.2126 * linearChannel(c.r) + 0.7152 * linearChannel(c.g) + 0.0722 * linearChannel(c.b);
}

export function contrastRatio(a: Rgb, b: Rgb): number {
  const [lighter, darker] = [relativeLuminance(a), relativeLuminance(b)].sort((x, y) => y - x);
  return (lighter + 0.05) / (darker + 0.05);
}

const toHex = (c: Rgb) =>
  `#${[c.r, c.g, c.b].map((v) => Math.round(v).toString(16).padStart(2, "0")).join("")}`;

/** Darken the brand until white text on it reaches WCAG AA (4.5:1). */
export function brandOnLight(brand: string, min = 4.5): string | null {
  const rgb = parseHex(brand);
  if (!rgb) return null;
  let current = rgb;
  for (let i = 0; i < 24 && contrastRatio(current, WHITE) < min; i++) {
    current = { r: current.r * 0.92, g: current.g * 0.92, b: current.b * 0.92 };
  }
  // Re-check the ROUNDED hex: float contrast can pass while the rounded
  // value lands marginally below `min` (e.g. #44eecc -> #268572 at
  // 4.487:1). Step from the rounded value until the returned hex itself
  // passes; colours that already pass return unchanged.
  for (let i = 0; i < 24; i++) {
    const rounded = parseHex(toHex(current));
    if (!rounded || contrastRatio(rounded, WHITE) >= min) return toHex(current);
    current = { r: rounded.r * 0.92, g: rounded.g * 0.92, b: rounded.b * 0.92 };
  }
  return toHex(current);
}

/** Lighten the brand until it reads on the dark theme's card surface. */
export function brandOnDark(brand: string, min = 4.5): string | null {
  const rgb = parseHex(brand);
  if (!rgb) return null;
  let current = rgb;
  for (let i = 0; i < 24 && contrastRatio(current, DARK_CARD) < min; i++) {
    current = {
      r: current.r + (255 - current.r) * 0.12,
      g: current.g + (255 - current.g) * 0.12,
      b: current.b + (255 - current.b) * 0.12,
    };
  }
  // Rounded re-check, as in brandOnLight: #4466aa used to return #5a78b4
  // at 4.480:1 on dark surfaces despite the float loop passing.
  for (let i = 0; i < 24; i++) {
    const rounded = parseHex(toHex(current));
    if (!rounded || contrastRatio(rounded, DARK_CARD) >= min) return toHex(current);
    current = {
      r: rounded.r + (255 - rounded.r) * 0.12,
      g: rounded.g + (255 - rounded.g) * 0.12,
      b: rounded.b + (255 - rounded.b) * 0.12,
    };
  }
  return toHex(current);
}
