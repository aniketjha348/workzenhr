import { describe, expect, test } from "bun:test";

import {
  LOCALE_TAGS,
  normalizeLocale,
  translate,
} from "@/shared/i18n";
import { en } from "@/shared/i18n/messages/en";
import { hi } from "@/shared/i18n/messages/hi";

// Issues #43/#48: deterministic English fallback, interpolation and locale
// formatting for the i18n foundation.

describe("i18n foundation", () => {
  test("English is the source catalogue and every Hindi key exists upstream", () => {
    for (const key of Object.keys(hi)) expect(Object.hasOwn(en, key)).toBe(true);
  });

  test("Hindi translates known keys and falls back to English for the rest", () => {
    expect(translate("hi", "auth.login.signIn")).toBe(hi["auth.login.signIn"]!);
    expect(translate("hi", "auth.login.signIn")).not.toBe(en["auth.login.signIn"]);
    // A key without a Hindi translation falls back to English, never blank.
    expect(translate("hi", "ess.checkIn.checkIn")).toBe(en["ess.checkIn.checkIn"]);
    expect(translate("hi", "ess.checkIn.checkIn")).not.toBe("");
  });

  test("English locale always renders the source text", () => {
    expect(translate("en", "auth.reset.requestTitle")).toBe(en["auth.reset.requestTitle"]);
  });

  test("interpolates variables and leaves unknown placeholders intact", () => {
    expect(translate("en", "auth.reset.checkEmailBody", { email: "a@corp.test" })).toContain("a@corp.test");
    expect(translate("en", "auth.reset.checkEmailBody", { other: "x" })).toContain("{email}");
  });

  test("hostile or missing locale values normalize to English", () => {
    expect(normalizeLocale("hi")).toBe("hi");
    expect(normalizeLocale("fr")).toBe("en");
    expect(normalizeLocale(null)).toBe("en");
    expect(normalizeLocale(undefined)).toBe("en");
    expect(normalizeLocale("__proto__")).toBe("en");
  });

  test("formatting tags are Indian English and Hindi", () => {
    expect(LOCALE_TAGS).toEqual({ en: "en-IN", hi: "hi-IN" });
    const date = new Date("2026-04-01T00:00:00Z");
    expect(date.toLocaleDateString(LOCALE_TAGS.en, { timeZone: "UTC" })).toContain("2026");
  });
});
