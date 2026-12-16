import { describe, expect, test } from "bun:test";

import {
  brandOnDark,
  brandOnLight,
  contrastRatio,
  parseHex,
} from "@/shared/utils/brand-color";
import { DEFAULT_BRAND_COLORS } from "@/shared/constants/app-constants";

const WHITE = { r: 255, g: 255, b: 255 };
const NEAR_BLACK = { r: 11, g: 11, b: 11 };

const contrastOnWhite = (hex: string) => contrastRatio(parseHex(hex)!, WHITE);
const contrastOnNearBlack = (hex: string) => contrastRatio(parseHex(hex)!, NEAR_BLACK);

describe("brandOnLight (rounded-hex AA guarantee)", () => {
  test("#44eecc regression: returned hex meets AA on white (was #268572 at 4.487:1)", () => {
    const returned = brandOnLight("#44eecc")!;
    expect(returned).not.toBe("#268572");
    expect(contrastOnWhite(returned)).toBeGreaterThanOrEqual(4.5);
    // Minimal fix: exactly one extra 0.92 step from the old rounded value.
    expect(returned).toBe("#237a69");
  });

  test("returned hex meets AA on white for sample brand colours", () => {
    for (const hex of ["#1E40AF", "#ffffff", "#000000", "#ff0000", "#ffff00", ...DEFAULT_BRAND_COLORS]) {
      const returned = brandOnLight(hex)!;
      expect(contrastOnWhite(returned)).toBeGreaterThanOrEqual(4.5);
    }
  });

  test("colours whose legacy rounded hex already passed are unchanged", () => {
    expect(brandOnLight("#1E40AF")).toBe("#1e40af");
    expect(brandOnLight("#059669")).toBe("#047f59");
    expect(brandOnLight("#ffffff")).toBe("#6f6f6f");
    expect(brandOnLight("#000000")).toBe("#000000");
  });

  test("custom min is honoured by the returned hex", () => {
    const returned = brandOnLight("#ffffff", 7)!;
    expect(contrastOnWhite(returned)).toBeGreaterThanOrEqual(7);
  });

  test("invalid input still returns null; 3-digit hex still works", () => {
    expect(brandOnLight("not-a-color")).toBeNull();
    expect(brandOnLight("#12345")).toBeNull();
    expect(contrastOnWhite(brandOnLight("#0f8")!)).toBeGreaterThanOrEqual(4.5);
  });
});

describe("brandOnDark (rounded-hex AA guarantee)", () => {
  test("#4466aa regression: returned hex meets AA on near-black (was #5a78b4 at 4.480:1)", () => {
    const returned = brandOnDark("#4466aa")!;
    expect(returned).not.toBe("#5a78b4");
    expect(contrastOnNearBlack(returned)).toBeGreaterThanOrEqual(4.5);
    // Minimal fix: exactly one extra lighten step from the old rounded value.
    expect(returned).toBe("#6e88bd");
  });

  test("returned hex meets AA on near-black for sample brand colours", () => {
    for (const hex of ["#1E40AF", "#ffffff", "#000000", "#ff0000", "#ffff00", ...DEFAULT_BRAND_COLORS]) {
      const returned = brandOnDark(hex)!;
      expect(contrastOnNearBlack(returned)).toBeGreaterThanOrEqual(4.5);
    }
  });

  test("colours whose legacy rounded hex already passed are unchanged", () => {
    expect(brandOnDark("#1E40AF")).toBe("#667dc8");
    expect(brandOnDark("#059669")).toBe("#059669");
    expect(brandOnDark("#ffffff")).toBe("#ffffff");
    expect(brandOnDark("#000000")).toBe("#898989");
  });

  test("invalid input still returns null", () => {
    expect(brandOnDark("")).toBeNull();
    expect(brandOnDark("#gggggg")).toBeNull();
  });
});
