// ERP-style appearance preferences (ported from @erp/common appearance types).
// Every preference here is honoured at runtime by AppearanceProvider, which
// maps it onto the WorkZen CSS custom properties in src/styles/tokens.css.

export type FontStyle = "Inter" | "Outfit" | "Roboto" | "Poppins" | "Lexend";
export type FontSize = "xs" | "sm" | "md" | "lg" | "xl";
export type ThemeMode = "light" | "dark" | "system";
export type LayoutDensity = "compact" | "comfortable" | "spacious";
export type SidebarStyle = "light" | "dark" | "accent" | "glass";
export type AnimationLevel = "none" | "subtle" | "full";
export type FontWeight = "light" | "normal" | "medium" | "semibold" | "bold";
export type LineHeight = "tight" | "normal" | "relaxed";

export interface AppearanceState {
  themeId: string;
  themeMode: ThemeMode;
  layoutDensity: LayoutDensity;
  sidebarStyle: SidebarStyle;
  animationLevel: AnimationLevel;
  fontFamily: FontStyle;
  fontSize: FontSize;
  fontWeight: FontWeight;
  lineHeight: LineHeight;
  /** Optional primary-colour override; empty string = use the theme's colour. */
  primaryColor: string;
  /** Base corner radius in px (drives --radius and the whole radius ladder). */
  borderRadius: number;
  glassmorphism: boolean;
}

/** Same storage key the ERP kit uses, so preferences survive a migration. */
export const APPEARANCE_LOCAL_STORAGE_KEY = "appearance-settings";

export const DEFAULT_APPEARANCE_SETTINGS: AppearanceState = {
  themeId: "default-light",
  themeMode: "light",
  layoutDensity: "comfortable",
  sidebarStyle: "light",
  animationLevel: "full",
  fontFamily: "Outfit",
  fontSize: "md",
  fontWeight: "normal",
  lineHeight: "normal",
  primaryColor: "",
  borderRadius: 12,
  glassmorphism: true,
};

export const FONT_FAMILY_OPTIONS: { value: FontStyle; label: string }[] = [
  { value: "Inter", label: "Inter" },
  { value: "Outfit", label: "Outfit" },
  { value: "Roboto", label: "Roboto" },
  { value: "Poppins", label: "Poppins" },
  { value: "Lexend", label: "Lexend" },
];

export const FONT_SIZE_OPTIONS: { value: FontSize; label: string; px: number }[] = [
  { value: "xs", label: "XS", px: 14 },
  { value: "sm", label: "S", px: 15 },
  { value: "md", label: "M", px: 16 },
  { value: "lg", label: "L", px: 17 },
  { value: "xl", label: "XL", px: 18 },
];

export const FONT_WEIGHT_OPTIONS: { value: FontWeight; label: string; weight: number }[] = [
  { value: "light", label: "Light", weight: 300 },
  { value: "normal", label: "Regular", weight: 400 },
  { value: "medium", label: "Medium", weight: 500 },
  { value: "semibold", label: "Semibold", weight: 600 },
  { value: "bold", label: "Bold", weight: 700 },
];

export const LINE_HEIGHT_OPTIONS: { value: LineHeight; label: string; valueCss: number }[] = [
  { value: "tight", label: "Tight", valueCss: 1.25 },
  { value: "normal", label: "Normal", valueCss: 1.5 },
  { value: "relaxed", label: "Relaxed", valueCss: 1.75 },
];

export const FONT_SIZE_PX: Record<FontSize, number> = { xs: 14, sm: 15, md: 16, lg: 17, xl: 18 };
export const FONT_WEIGHT_VALUE: Record<FontWeight, number> = {
  light: 300,
  normal: 400,
  medium: 500,
  semibold: 600,
  bold: 700,
};
export const LINE_HEIGHT_VALUE: Record<LineHeight, number> = { tight: 1.25, normal: 1.5, relaxed: 1.75 };

export const DENSITY_OPTIONS: {
  value: LayoutDensity;
  label: string;
  pagePadding: string;
  contentGap: string;
}[] = [
  { value: "compact", label: "Compact", pagePadding: "0.75rem", contentGap: "1rem" },
  { value: "comfortable", label: "Comfortable", pagePadding: "1.25rem", contentGap: "1.5rem" },
  { value: "spacious", label: "Spacious", pagePadding: "2rem", contentGap: "2.5rem" },
];

export const SIDEBAR_STYLE_OPTIONS: { value: SidebarStyle; label: string }[] = [
  { value: "light", label: "Light bar" },
  { value: "dark", label: "Dark bar" },
  { value: "accent", label: "Accent bar" },
  { value: "glass", label: "Glass bar" },
];

export const ANIMATION_LEVEL_OPTIONS: { value: AnimationLevel; label: string }[] = [
  { value: "none", label: "None" },
  { value: "subtle", label: "Subtle" },
  { value: "full", label: "Full" },
];
