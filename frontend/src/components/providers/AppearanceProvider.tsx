"use client";

// ERP-style appearance engine for WorkZen.
//
// Ported from @erp/common ThemeContext + types/appearance, adapted to the
// WorkZen token layer: instead of the erp-ui-package's own --color-* classes,
// this provider writes the same preferences onto WorkZen's semantic CSS
// custom properties (--primary, --background, --card, --radius ...) in
// src/styles/tokens.css, so every existing utility (bg-primary, bg-card,
// text-muted-foreground, rounded-lg ...) follows the selected theme,
// density, radius, font and animation level.
//
// The `.dark` class stays owned by next-themes (its inline script avoids a
// flash on first paint); the provider just keeps next-themes' mode in sync
// with `preferences.themeMode`.

import {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useSyncExternalStore,
  type ReactNode,
} from "react";
import { useTheme as useNextTheme } from "next-themes";
import {
  APPEARANCE_LOCAL_STORAGE_KEY,
  DEFAULT_APPEARANCE_SETTINGS,
  FONT_SIZE_PX,
  FONT_WEIGHT_VALUE,
  LINE_HEIGHT_VALUE,
  DENSITY_OPTIONS,
  type AnimationLevel,
  type AppearanceState,
  type FontSize,
  type FontStyle,
  type FontWeight,
  type LayoutDensity,
  type LineHeight,
  type SidebarStyle,
  type ThemeMode,
} from "@/lib/theming/appearance";
import {
  defaultDarkTheme,
  defaultLightTheme,
  staticThemes,
  type Theme,
  type ThemeColors,
} from "@/lib/theming/erp-themes";
import { contrastRatio } from "@/lib/theming/color-derivation";
import { brandOnDark, brandOnLight } from "@/shared/utils/brand-color";

export interface AppearanceContextValue {
  theme: Theme;
  preferences: AppearanceState;
  availableThemes: Theme[];
  isDarkMode: boolean;
  isLoading: boolean;
  setTheme: (themeId: string) => void;
  setThemeMode: (mode: ThemeMode) => void;
  setLayoutDensity: (density: LayoutDensity) => void;
  setSidebarStyle: (style: SidebarStyle) => void;
  setAnimationLevel: (level: AnimationLevel) => void;
  setPrimaryColor: (color: string) => void;
  setCustomColors: (colors: Partial<ThemeColors>) => void;
  setFontFamily: (font: FontStyle) => void;
  setFontSize: (size: FontSize) => void;
  setFontWeight: (weight: FontWeight) => void;
  setLineHeight: (height: LineHeight) => void;
  setBorderRadius: (radius: number) => void;
  setGlassmorphism: (enabled: boolean) => void;
  resetToDefault: () => void;
  toggleDarkMode: () => void;
}

const AppearanceContext = createContext<AppearanceContextValue | undefined>(undefined);

// Tiny external store over localStorage so preferences survive reloads and
// sync across tabs without calling setState from an effect (React 19 lint).
let cachedRaw: string | null | undefined;
let cachedPrefs: AppearanceState = DEFAULT_APPEARANCE_SETTINGS;
const listeners = new Set<() => void>();

function readPreferences(): AppearanceState {
  try {
    const raw = window.localStorage.getItem(APPEARANCE_LOCAL_STORAGE_KEY);
    if (raw === cachedRaw) return cachedPrefs;
    cachedRaw = raw;
    cachedPrefs = raw
      ? { ...DEFAULT_APPEARANCE_SETTINGS, ...(JSON.parse(raw) as Partial<AppearanceState>) }
      : DEFAULT_APPEARANCE_SETTINGS;
  } catch {
    // corrupt or unavailable storage -> defaults
    cachedPrefs = DEFAULT_APPEARANCE_SETTINGS;
  }
  return cachedPrefs;
}

function writePreferences(prefs: AppearanceState) {
  cachedRaw = JSON.stringify(prefs);
  cachedPrefs = prefs;
  try {
    window.localStorage.setItem(APPEARANCE_LOCAL_STORAGE_KEY, cachedRaw);
  } catch {
    // private mode / quota -> keep in-memory value
  }
  listeners.forEach((listener) => listener());
}

function subscribePreferences(listener: () => void): () => void {
  listeners.add(listener);
  const onStorage = (e: StorageEvent) => {
    if (e.key === APPEARANCE_LOCAL_STORAGE_KEY) {
      cachedRaw = undefined;
      listener();
    }
  };
  window.addEventListener("storage", onStorage);
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", onStorage);
  };
}

const getServerPreferences = () => DEFAULT_APPEARANCE_SETTINGS;

/** Pick readable text for a solid fill (white vs near-black). */
function onColor(background: string): string {
  const white = contrastRatio(background, "#ffffff");
  const black = contrastRatio(background, "#0b1220");
  return (white ?? 0) >= (black ?? 0) ? "#ffffff" : "#0b1220";
}

function subtle(color: string, surface: string, amount = 14): string {
  return `color-mix(in srgb, ${color} ${amount}%, ${surface})`;
}

/**
 * Pure mapping: active theme + preferences -> CSS custom properties.
 * Exported so the mapping can be unit-tested without a DOM.
 */
export function buildAppearanceVars(
  theme: Theme,
  prefs: AppearanceState,
  isDark: boolean
): Record<string, string> {
  const effectiveTheme = isDark
    ? theme.isDark
      ? theme
      : defaultDarkTheme
    : theme.isDark
      ? defaultLightTheme
      : theme;
  const c = effectiveTheme.colors;
  const primaryOverride = prefs.primaryColor?.trim();
  const primary = primaryOverride || c.primary;
  const primaryForeground = onColor(primary);
  // AA-safe brand text colour for the active surface (small labels/links on
  // neutral backgrounds), independent of the solid-fill --primary.
  const primaryStrong =
    (isDark ? brandOnDark(primary, 5.2) : brandOnLight(primary, 5.2)) ?? primary;
  // Derived brand surfaces must keep following the tenant's BrandTheme
  // (which sets --brand-primary / --brand-primary-dark) before falling back
  // to the user's appearance primary.
  const brandRef = isDark ? `var(--brand-primary-dark, ${primary})` : `var(--brand-primary, ${primary})`;

  const vars: Record<string, string> = {
    // Brand (tokens.css resolves --primary as brand-primary > app-primary > default)
    "--app-primary": primary,
    "--app-primary-dark": primary,
    "--app-primary-foreground": primaryForeground,
    "--app-primary-dark-foreground": primaryForeground,
    "--app-primary-strong": primaryStrong,
    "--app-primary-dark-strong": primaryStrong,

    // Surfaces & text
    "--background": c.background,
    "--canvas": c.background,
    "--foreground": c.text,
    "--card": c.surface,
    "--card-foreground": c.cardForeground,
    "--popover": c.surface,
    "--popover-foreground": c.text,
    "--secondary": c.surfaceHover,
    "--secondary-foreground": c.text,
    "--muted": c.surfaceHover,
    "--muted-foreground": c.textMuted,
    "--accent": c.surfaceHover,
    "--accent-foreground": c.text,
    "--border": c.border,
    "--input": c.borderLight,
    "--surface-raised": c.surface,
    "--surface-sunken": c.surfaceHover,

    // Semantic status
    "--success": c.success,
    "--success-foreground": onColor(c.success),
    "--success-subtle": subtle(c.success, c.surface, 15),
    "--warning": c.warning,
    "--warning-foreground": onColor(c.warning),
    "--warning-subtle": subtle(c.warning, c.surface, 16),
    "--info": c.info,
    "--info-foreground": onColor(c.info),
    "--info-subtle": subtle(c.info, c.surface, 15),
    "--danger": c.error,
    "--danger-foreground": onColor(c.error),
    "--danger-subtle": subtle(c.error, c.surface, 15),
    "--destructive": c.error,
    "--destructive-foreground": onColor(c.error),
    "--neutral": c.textSecondary,
    "--neutral-foreground": onColor(c.textSecondary),
    "--neutral-subtle": c.surfaceHover,

    // Charts
    "--chart-1": brandRef,
    "--chart-2": c.secondary,
    "--chart-3": c.warning,
    "--chart-4": c.error,
    "--chart-5": c.info,

    // Radius ladder (Tailwind utilities derive from --radius)
    "--radius": `${prefs.borderRadius}px`,

    // Typography
    "--app-font-sans": `var(--font-${prefs.fontFamily.toLowerCase()}), '${prefs.fontFamily}', system-ui, sans-serif`,
    "--app-font-weight": String(FONT_WEIGHT_VALUE[prefs.fontWeight] ?? 400),
    "--app-line-height": String(LINE_HEIGHT_VALUE[prefs.lineHeight] ?? 1.5),

    // Sidebar style
    "--sidebar": c.surface,
    "--sidebar-foreground": c.text,
    "--sidebar-primary": brandRef,
    "--sidebar-primary-foreground": primaryForeground,
    "--sidebar-accent": c.surfaceHover,
    "--sidebar-accent-foreground": c.text,
    "--sidebar-border": c.border,
    "--sidebar-ring": brandRef,

    // Elevation
    "--shadow-card-raw": effectiveTheme.shadows.sm,
    "--shadow-pop-raw": effectiveTheme.shadows.md,
    "--shadow-modal-raw": effectiveTheme.shadows.xl,
  };

  if (prefs.sidebarStyle === "dark") {
    const darkSurface = isDark ? "#020617" : "#0F172A";
    vars["--sidebar"] = darkSurface;
    vars["--sidebar-foreground"] = "#F1F5F9";
    vars["--sidebar-primary"] = brandRef;
    vars["--sidebar-primary-foreground"] = onColor(primary);
    vars["--sidebar-accent"] = "#1E293B";
    vars["--sidebar-accent-foreground"] = "#F8FAFC";
    vars["--sidebar-border"] = "#1E293B";
  } else if (prefs.sidebarStyle === "accent") {
    vars["--sidebar"] = brandRef;
    vars["--sidebar-foreground"] = primaryForeground;
    vars["--sidebar-primary"] = primaryForeground;
    vars["--sidebar-primary-foreground"] = brandRef;
    vars["--sidebar-accent"] = `color-mix(in srgb, ${brandRef} 82%, #000)`;
    vars["--sidebar-accent-foreground"] = primaryForeground;
    vars["--sidebar-border"] = `color-mix(in srgb, ${brandRef} 75%, #000)`;
  } else if (prefs.sidebarStyle === "glass") {
    vars["--sidebar"] = `color-mix(in srgb, ${c.surface} 72%, transparent)`;
    vars["--sidebar-foreground"] = c.text;
    vars["--sidebar-primary"] = brandRef;
    vars["--sidebar-primary-foreground"] = primaryForeground;
    vars["--sidebar-accent"] = c.surfaceHover;
    vars["--sidebar-accent-foreground"] = c.text;
    vars["--sidebar-border"] = c.border;
  }

  // Density
  const density = DENSITY_OPTIONS.find((d) => d.value === prefs.layoutDensity) ?? DENSITY_OPTIONS[1];
  vars["--page-padding"] = density.pagePadding;
  vars["--content-gap"] = density.contentGap;

  return vars;
}

export function AppearanceProvider({ children }: { children: ReactNode }) {
  const { resolvedTheme, setTheme: setNextTheme } = useNextTheme();
  const preferences = useSyncExternalStore(subscribePreferences, readPreferences, getServerPreferences);

  const availableThemes = staticThemes;

  const theme = useMemo(
    () => availableThemes.find((t) => t.id === preferences.themeId) ?? defaultLightTheme,
    [availableThemes, preferences.themeId]
  );

  const isDarkMode = useMemo(() => {
    if (preferences.themeMode === "system") return resolvedTheme === "dark";
    return preferences.themeMode === "dark" || theme.isDark;
  }, [preferences.themeMode, resolvedTheme, theme.isDark]);

  // Keep next-themes' .dark class in sync with our mode.
  useEffect(() => {
    setNextTheme(preferences.themeMode);
  }, [preferences.themeMode, setNextTheme]);

  // Apply preferences to <html> whenever they change.
  useEffect(() => {
    if (typeof document === "undefined") return;
    const root = document.documentElement;
    const vars = buildAppearanceVars(theme, preferences, isDarkMode);
    for (const [name, value] of Object.entries(vars)) {
      root.style.setProperty(name, value);
    }
    root.style.fontSize = `${FONT_SIZE_PX[preferences.fontSize] ?? 16}px`;
    // Shift the whole weight scale, mirroring the ERP appearance engine.
    const baseWeight = FONT_WEIGHT_VALUE[preferences.fontWeight] ?? 400;
    const offset = baseWeight - 400;
    for (const [key, original] of Object.entries({ light: 300, normal: 400, medium: 500, semibold: 600, bold: 700 })) {
      root.style.setProperty(
        `--app-weight-${key}`,
        String(Math.min(900, Math.max(100, original + offset)))
      );
    }
    root.setAttribute("data-sidebar-style", preferences.sidebarStyle);
    root.setAttribute("data-animation-level", preferences.animationLevel);
    root.setAttribute("data-layout-density", preferences.layoutDensity);
    root.classList.toggle("glassmorphism-enabled", preferences.glassmorphism);
    // Glass variables consumed by the tokens.css chrome surfaces.
    root.style.setProperty("--glass-blur", preferences.glassmorphism ? "12px" : "0px");
    root.style.setProperty("--glass-opacity", preferences.glassmorphism ? "0.8" : "1");
    root.style.setProperty(
      "--glass-border",
      preferences.glassmorphism ? "rgba(255, 255, 255, 0.1)" : "transparent"
    );
  }, [theme, preferences, isDarkMode]);

  const value = useMemo<AppearanceContextValue>(
    () => ({
      theme,
      preferences,
      availableThemes,
      isDarkMode,
      isLoading: false,
      ...appearanceActions,
      toggleDarkMode: () => appearanceActions.setThemeMode(isDarkMode ? "light" : "dark"),
    }),
    [theme, preferences, availableThemes, isDarkMode]
  );

  return <AppearanceContext.Provider value={value}>{children}</AppearanceContext.Provider>;
}

// Shared action set over the external store: works inside the provider and
// as a headless fallback for isolated component renders (unit tests).
function updatePreferences(updater: (prev: AppearanceState) => AppearanceState) {
  writePreferences(updater(readPreferences()));
}

function patchPreferences(partial: Partial<AppearanceState>) {
  updatePreferences((prev) => ({ ...prev, ...partial }));
}

const appearanceActions = {
  setTheme: (themeId: string) => {
    updatePreferences((prev) => {
      const next = staticThemes.find((t) => t.id === themeId);
      if (!next) return prev;
      const themeMode: ThemeMode = next.isDark ? "dark" : prev.themeMode === "dark" ? "light" : prev.themeMode;
      return { ...prev, themeId, themeMode };
    });
  },
  setThemeMode: (themeMode: ThemeMode) => {
    updatePreferences((prev) => {
      const current = staticThemes.find((t) => t.id === prev.themeId) ?? defaultLightTheme;
      let themeId = prev.themeId;
      if (themeMode === "dark" && !current.isDark) themeId = defaultDarkTheme.id;
      else if (themeMode === "light" && current.isDark) themeId = defaultLightTheme.id;
      return { ...prev, themeId, themeMode };
    });
  },
  setLayoutDensity: (layoutDensity: LayoutDensity) => patchPreferences({ layoutDensity }),
  setSidebarStyle: (sidebarStyle: SidebarStyle) => patchPreferences({ sidebarStyle }),
  setAnimationLevel: (animationLevel: AnimationLevel) => patchPreferences({ animationLevel }),
  setPrimaryColor: (primaryColor: string) => patchPreferences({ primaryColor }),
  setCustomColors: (colors: Partial<ThemeColors>) => {
    if (colors.primary) patchPreferences({ primaryColor: colors.primary });
  },
  setFontFamily: (fontFamily: FontStyle) => patchPreferences({ fontFamily }),
  setFontSize: (fontSize: FontSize) => patchPreferences({ fontSize }),
  setFontWeight: (fontWeight: FontWeight) => patchPreferences({ fontWeight }),
  setLineHeight: (lineHeight: LineHeight) => patchPreferences({ lineHeight }),
  setBorderRadius: (borderRadius: number) => patchPreferences({ borderRadius }),
  setGlassmorphism: (glassmorphism: boolean) => patchPreferences({ glassmorphism }),
  resetToDefault: () => updatePreferences(() => DEFAULT_APPEARANCE_SETTINGS),
};

export function useAppearance(): AppearanceContextValue {
  const context = useContext(AppearanceContext);
  // Subscribe unconditionally so the headless fallback stays reactive
  // (isolated component renders without the provider still work).
  const preferences = useSyncExternalStore(subscribePreferences, readPreferences, getServerPreferences);
  return useMemo(() => {
    if (context) return context;
    const theme = staticThemes.find((t) => t.id === preferences.themeId) ?? defaultLightTheme;
    const isDarkMode = preferences.themeMode === "dark" || theme.isDark;
    return {
      theme,
      preferences,
      availableThemes: staticThemes,
      isDarkMode,
      isLoading: false,
      ...appearanceActions,
      toggleDarkMode: () => appearanceActions.setThemeMode(isDarkMode ? "light" : "dark"),
    };
  }, [context, preferences]);
}

/** Returns theme colours with the user's primary override applied. */
export function useAppearanceColors(): ThemeColors {
  const { theme, preferences } = useAppearance();
  const colors = { ...theme.colors };
  if (preferences.primaryColor) colors.primary = preferences.primaryColor;
  return colors;
}
