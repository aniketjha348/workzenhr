export type ThemeMode = "light" | "dark" | "system";

export interface WorkZenTheme {
  id: string;
  name: string;
  mode: "light" | "dark";
  primary: string;
  background: string;
  foreground: string;
  border: string;
  mutedForeground: string;
}
