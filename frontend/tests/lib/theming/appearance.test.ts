import { describe, expect, test } from "bun:test";

import { buildAppearanceVars } from "@/components/providers/AppearanceProvider";
import {
  DEFAULT_APPEARANCE_SETTINGS,
  FONT_FAMILY_OPTIONS,
  type AppearanceState,
} from "@/lib/theming/appearance";
import {
  cyberNeonTheme,
  defaultDarkTheme,
  defaultLightTheme,
  forestLightTheme,
  getDarkThemes,
  getLightThemes,
  oceanLightTheme,
  staticThemes,
} from "@/lib/theming/erp-themes";

const prefs = (overrides: Partial<AppearanceState> = {}): AppearanceState => ({
  ...DEFAULT_APPEARANCE_SETTINGS,
  ...overrides,
});

describe("ERP theme catalogue", () => {
  test("includes the 11 ported themes with light and dark families", () => {
    expect(staticThemes).toHaveLength(11);
    expect(getLightThemes()).toHaveLength(6);
    expect(getDarkThemes()).toHaveLength(5);
    expect(defaultLightTheme.colors.primary.toLowerCase()).toBe("#2563eb");
    expect(defaultDarkTheme.isDark).toBe(true);
    expect(oceanLightTheme.id).toBe("ocean-light");
    expect(cyberNeonTheme.id).toBe("cyber-neon");
  });

  test("all five selectable fonts are covered by the style loader list", () => {
    expect(FONT_FAMILY_OPTIONS.map((f) => f.value)).toEqual([
      "Inter",
      "Outfit",
      "Roboto",
      "Poppins",
      "Lexend",
    ]);
  });
});

describe("buildAppearanceVars", () => {
  test("maps the default light theme onto WorkZen tokens", () => {
    const vars = buildAppearanceVars(defaultLightTheme, prefs(), false);
    expect(vars["--app-primary"]).toBe("#2563EB");
    expect(vars["--app-primary-foreground"]).toBe("#ffffff");
    // Text-safe brand variant is the AA(5.2) derivation of the same primary.
    expect(vars["--app-primary-strong"]).toBe("#225bd8");
    expect(vars["--background"]).toBe("#F8FAFC");
    expect(vars["--card"]).toBe("#FFFFFF");
    expect(vars["--foreground"]).toBe("#1E293B");
    expect(vars["--radius"]).toBe("12px");
    expect(vars["--app-font-sans"]).toContain("--font-inter");
  });

  test("primary-colour override wins over the theme colour", () => {
    const vars = buildAppearanceVars(
      defaultLightTheme,
      prefs({ primaryColor: "#e11d48" }),
      false
    );
    expect(vars["--app-primary"]).toBe("#e11d48");
    // Brand-aware: tenant BrandTheme still wins before the appearance primary.
    expect(vars["--sidebar-primary"]).toBe("var(--brand-primary, #e11d48)");
    expect(vars["--chart-1"]).toBe("var(--brand-primary, #e11d48)");
  });

  test("dark mode swaps a light theme for the default dark palette", () => {
    const vars = buildAppearanceVars(defaultLightTheme, prefs({ themeMode: "dark" }), true);
    expect(vars["--background"]).toBe("#0F172A");
    expect(vars["--card"]).toBe("#1E293B");
    expect(vars["--app-primary"]).toBe("#60A5FA");
  });

  test("tokens follow the selected palette family, radius, density and sidebar style", () => {
    const vars = buildAppearanceVars(
      forestLightTheme,
      prefs({ borderRadius: 4, layoutDensity: "compact", sidebarStyle: "dark" }),
      false
    );
    expect(vars["--app-primary"]).toBe("#059669");
    expect(vars["--background"]).toBe("#F0FDF4");
    expect(vars["--radius"]).toBe("4px");
    expect(vars["--page-padding"]).toBe("0.75rem");
    expect(vars["--sidebar"]).toBe("#0F172A");
    expect(vars["--sidebar-foreground"]).toBe("#F1F5F9");
  });
});
