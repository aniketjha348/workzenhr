"use client";

import React, { createContext, useContext, useEffect, useMemo, useState } from "react";
import type { ThemeMode, WorkZenTheme } from "../types/appearance";
import { getThemeById, workzenDark, workzenLight } from "./staticThemes";

interface ThemeContextValue {
  theme: WorkZenTheme;
  mode: ThemeMode;
  setMode: (mode: ThemeMode) => void;
  setThemeId: (id: string) => void;
  isDark: boolean;
}

const ThemeContext = createContext<ThemeContextValue | undefined>(undefined);

function applyVars(theme: WorkZenTheme) {
  if (typeof document === "undefined") return;
  const root = document.documentElement;
  root.style.setProperty("--wz-primary", theme.primary);
  root.style.setProperty("--wz-background", theme.background);
  root.style.setProperty("--wz-foreground", theme.foreground);
  root.style.setProperty("--wz-border", theme.border);
  root.style.setProperty("--wz-muted-foreground", theme.mutedForeground);
  root.classList.toggle("wz-dark", theme.mode === "dark");
}

export function ThemeProvider({
  children,
  defaultThemeId = workzenLight.id,
}: {
  children: React.ReactNode;
  defaultThemeId?: string;
}) {
  const [mode, setMode] = useState<ThemeMode>("light");
  const [themeId, setThemeId] = useState(defaultThemeId);

  const theme = useMemo(() => {
    if (mode === "dark") return workzenDark;
    if (mode === "light") return getThemeById(themeId).mode === "dark" ? workzenLight : getThemeById(themeId);
    return workzenLight;
  }, [mode, themeId]);

  useEffect(() => applyVars(theme), [theme]);

  const value = useMemo<ThemeContextValue>(
    () => ({ theme, mode, setMode, setThemeId, isDark: theme.mode === "dark" }),
    [theme, mode]
  );

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>;
}

export function useTheme(): ThemeContextValue {
  const ctx = useContext(ThemeContext);
  if (!ctx) throw new Error("useTheme must be used within ThemeProvider");
  return ctx;
}

export function useThemeColors() {
  return useTheme().theme;
}

export function useIsDarkMode() {
  return useTheme().isDark;
}
