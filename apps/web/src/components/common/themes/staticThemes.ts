import type { WorkZenTheme } from "../types/appearance";

export const workzenLight: WorkZenTheme = {
  id: "workzen-light",
  name: "WorkZen Light",
  mode: "light",
  primary: "#047857",
  background: "#ffffff",
  foreground: "#1c1917",
  border: "#e7e5e4",
  mutedForeground: "#78716c",
};

export const workzenDark: WorkZenTheme = {
  id: "workzen-dark",
  name: "WorkZen Dark",
  mode: "dark",
  primary: "#34d399",
  background: "#0c0a09",
  foreground: "#f5f5f4",
  border: "#292524",
  mutedForeground: "#a8a29e",
};

export const staticThemes: WorkZenTheme[] = [workzenLight, workzenDark];

export const DEFAULT_THEME_ID = workzenLight.id;
export const DEFAULT_DARK_THEME_ID = workzenDark.id;

export function getThemeById(id: string): WorkZenTheme {
  return staticThemes.find((t) => t.id === id) || workzenLight;
}

export function getLightThemes(): WorkZenTheme[] {
  return staticThemes.filter((t) => t.mode === "light");
}

export function getDarkThemes(): WorkZenTheme[] {
  return staticThemes.filter((t) => t.mode === "dark");
}
