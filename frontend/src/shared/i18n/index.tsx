"use client";

// WorkZen HR - lightweight i18n foundation (issues #43/#48).
//
// No runtime dependency: a typed message catalogue (English is the source),
// per-key fallback to English, {placeholder} interpolation, and locale-aware
// date/number formatting. The active locale is a per-user ACCOUNT preference
// (auth preferences API, key "language"), not a device setting, so it
// follows the user across devices; the provider is mounted by the tenant
// shell and the language control lives in My account > Preferences.
//
// Deterministic fallback rule: t(key) renders hi[key] only when it exists
// and is non-empty, otherwise en[key], otherwise the key itself - a missing
// translation can never render blank text.

import { createContext, useContext, useEffect, useMemo, type ReactNode } from "react";
import { en, type MessageKey } from "./messages/en";
import { hi } from "./messages/hi";

export type SupportedLocale = "en" | "hi";
export const SUPPORTED_LOCALES: readonly SupportedLocale[] = ["en", "hi"];
/** BCP-47 tag used for Intl formatting per locale. */
export const LOCALE_TAGS: Record<SupportedLocale, string> = { en: "en-IN", hi: "hi-IN" };

const CATALOGUES: Record<SupportedLocale, Partial<Record<MessageKey, string>>> = { en, hi };

export type TranslateVars = Record<string, string | number>;

export function normalizeLocale(value: string | null | undefined): SupportedLocale {
  return value === "hi" ? "hi" : "en";
}

/** Pure translate with English fallback and {var} interpolation. */
export function translate(
  locale: SupportedLocale,
  key: MessageKey,
  vars?: TranslateVars
): string {
  const raw = CATALOGUES[locale]?.[key] || en[key] || key;
  if (!vars) return raw;
  return raw.replace(/\{(\w+)\}/g, (match, name: string) =>
    Object.hasOwn(vars, name) ? String(vars[name]) : match
  );
}

export interface I18nValue {
  locale: SupportedLocale;
  t: (key: MessageKey, vars?: TranslateVars) => string;
  formatDate: (value: string | number | Date, options?: Intl.DateTimeFormatOptions) => string;
  formatNumber: (value: number, options?: Intl.NumberFormatOptions) => string;
}

const fallbackValue: I18nValue = {
  locale: "en",
  t: (key, vars) => translate("en", key, vars),
  formatDate: (value, options) =>
    new Date(value).toLocaleDateString(LOCALE_TAGS.en, options ?? { day: "numeric", month: "long", year: "numeric" }),
  formatNumber: (value, options) => value.toLocaleString(LOCALE_TAGS.en, options),
};

const I18nContext = createContext<I18nValue>(fallbackValue);

export function I18nProvider({ locale, children }: { locale: SupportedLocale; children: ReactNode }) {
  // The server-rendered document is en-IN. When a signed-in user switches to
  // Hindi, screen readers must be told the page language changed too.
  useEffect(() => {
    document.documentElement.lang = LOCALE_TAGS[locale];
  }, [locale]);
  const value = useMemo<I18nValue>(() => {
    const tag = LOCALE_TAGS[locale];
    return {
      locale,
      t: (key, vars) => translate(locale, key, vars),
      formatDate: (date, options) =>
        new Date(date).toLocaleDateString(tag, options ?? { day: "numeric", month: "long", year: "numeric" }),
      formatNumber: (number, options) => number.toLocaleString(tag, options),
    };
  }, [locale]);
  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}

/** Returns English defaults outside a provider (marketing, platform, tests). */
export function useI18n(): I18nValue {
  return useContext(I18nContext);
}
