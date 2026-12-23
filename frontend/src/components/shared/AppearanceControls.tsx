"use client";

// Full ERP-style appearance controls (theme palette, mode, accent colour,
// typography, density, sidebar style, radius, glass and animation level).
// Shared by the header ThemeSwitcher popover and My account > Preferences.

import { Check, Monitor, Moon, RotateCcw, Sun } from "lucide-react";
import { useAppearance } from "@/components/providers/AppearanceProvider";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { Segmented } from "@/components/shared/SegmentedTabs";
import {
  ANIMATION_LEVEL_OPTIONS,
  DENSITY_OPTIONS,
  FONT_FAMILY_OPTIONS,
  FONT_SIZE_OPTIONS,
  FONT_WEIGHT_OPTIONS,
  LINE_HEIGHT_OPTIONS,
  SIDEBAR_STYLE_OPTIONS,
  type AnimationLevel,
  type FontSize,
  type FontStyle,
  type FontWeight,
  type LayoutDensity,
  type LineHeight,
  type SidebarStyle,
  type ThemeMode,
} from "@/lib/theming/appearance";
import { cn } from "@/shared/utils/cn";

function SectionLabel({ children }: { children: React.ReactNode }) {
  return <p className="text-2xs font-semibold uppercase tracking-wider text-muted-foreground">{children}</p>;
}

function Row({ label, hint, children }: { label: string; hint?: string; children: React.ReactNode }) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-2">
      <div className="min-w-0">
        <p className="text-sm font-medium text-foreground">{label}</p>
        {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
      </div>
      {children}
    </div>
  );
}

const selectClass =
  "h-9 rounded-lg border border-input bg-background px-2.5 text-sm text-foreground outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:min-h-11";

export function AppearanceControls({ compact = false, showMode = true }: { compact?: boolean; showMode?: boolean }) {
  const {
    preferences: prefs,
    availableThemes,
    theme,
    setTheme,
    setThemeMode,
    setPrimaryColor,
    setFontFamily,
    setFontSize,
    setFontWeight,
    setLineHeight,
    setLayoutDensity,
    setSidebarStyle,
    setAnimationLevel,
    setBorderRadius,
    setGlassmorphism,
    resetToDefault,
  } = useAppearance();

  const lightThemes = availableThemes.filter((t) => !t.isDark);
  const darkThemes = availableThemes.filter((t) => t.isDark);
  const activePrimary = prefs.primaryColor || theme.colors.primary;

  return (
    <div className={cn("space-y-5", compact && "space-y-4")}>
      {/* Theme mode */}
      {showMode && (
      <div className="space-y-2">
        <SectionLabel>Mode</SectionLabel>
        <div className="inline-flex h-9 items-center rounded-lg bg-muted p-[3px] max-sm:h-11" role="group" aria-label="Colour mode">
          {(
            [
              { value: "light", label: "Light", icon: Sun },
              { value: "dark", label: "Dark", icon: Moon },
              { value: "system", label: "System", icon: Monitor },
            ] as const
          ).map(({ value, label, icon: Icon }) => (
            <button
              key={value}
              type="button"
              data-compact=""
              data-no-press=""
              aria-pressed={prefs.themeMode === value}
              onClick={() => setThemeMode(value as ThemeMode)}
              className={cn(
                "inline-flex h-full items-center gap-1.5 rounded-md px-2.5 text-sm font-medium outline-none transition-colors focus-visible:ring-[3px] focus-visible:ring-ring/50",
                prefs.themeMode === value
                  ? "bg-background text-foreground shadow-xs"
                  : "text-muted-foreground hover:text-foreground"
              )}
            >
              <Icon className="h-3.5 w-3.5" aria-hidden="true" />
              {label}
            </button>
          ))}
        </div>
      </div>
      )}

      {/* Theme palette grid */}
      <div className="space-y-2">
        <SectionLabel>Theme</SectionLabel>
        <div className="grid grid-cols-3 gap-2">
          {lightThemes.map((t) => (
            <ThemeCard key={t.id} t={t} active={prefs.themeId === t.id} onSelect={() => setTheme(t.id)} />
          ))}
        </div>
        <div className="grid grid-cols-3 gap-2">
          {darkThemes.map((t) => (
            <ThemeCard key={t.id} t={t} active={prefs.themeId === t.id} onSelect={() => setTheme(t.id)} />
          ))}
        </div>
      </div>

      {/* Accent colour */}
      <div className="space-y-2">
        <SectionLabel>Accent colour</SectionLabel>
        <div className="flex items-center gap-2">
          <input
            type="color"
            aria-label="Primary accent colour"
            value={activePrimary}
            onChange={(e) => setPrimaryColor(e.target.value)}
            className="h-9 w-12 cursor-pointer rounded-lg border border-input bg-background p-1 max-sm:h-11 max-sm:w-14"
          />
          <code className="rounded-md bg-muted px-2 py-1 font-mono text-xs text-muted-foreground">{activePrimary}</code>
          {prefs.primaryColor && (
            <button
              type="button"
              onClick={() => setPrimaryColor("")}
              className="inline-flex items-center text-xs font-medium text-primary-strong underline-offset-2 hover:underline max-sm:min-h-11"
            >
              Use theme colour
            </button>
          )}
        </div>
      </div>

      {/* Typography */}
      <div className="space-y-3">
        <SectionLabel>Typography</SectionLabel>
        <Row label="Font">
          <select
            aria-label="Font family"
            className={selectClass}
            value={prefs.fontFamily}
            onChange={(e) => setFontFamily(e.target.value as FontStyle)}
          >
            {FONT_FAMILY_OPTIONS.map((f) => (
              <option key={f.value} value={f.value}>
                {f.label}
              </option>
            ))}
          </select>
        </Row>
        <Row label="Font size">
          <Segmented
            aria-label="Font size"
            options={FONT_SIZE_OPTIONS.map((o) => ({ value: o.value, label: o.label }))}
            value={prefs.fontSize}
            onChange={(v) => setFontSize(v as FontSize)}
          />
        </Row>
        <Row label="Font weight">
          <select
            aria-label="Font weight"
            className={selectClass}
            value={prefs.fontWeight}
            onChange={(e) => setFontWeight(e.target.value as FontWeight)}
          >
            {FONT_WEIGHT_OPTIONS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </select>
        </Row>
        <Row label="Line height">
          <Segmented
            aria-label="Line height"
            options={LINE_HEIGHT_OPTIONS.map((o) => ({ value: o.value, label: o.label }))}
            value={prefs.lineHeight}
            onChange={(v) => setLineHeight(v as LineHeight)}
          />
        </Row>
      </div>

      {/* Layout */}
      <div className="space-y-3">
        <SectionLabel>Layout</SectionLabel>
        <Row label="Density">
          <Segmented
            aria-label="Layout density"
            options={DENSITY_OPTIONS.map((o) => ({ value: o.value, label: o.label }))}
            value={prefs.layoutDensity}
            onChange={(v) => setLayoutDensity(v as LayoutDensity)}
          />
        </Row>
        <Row label="Sidebar style">
          <Segmented
            aria-label="Sidebar style"
            options={SIDEBAR_STYLE_OPTIONS.map((o) => ({ value: o.value, label: o.label }))}
            value={prefs.sidebarStyle}
            onChange={(v) => setSidebarStyle(v as SidebarStyle)}
          />
        </Row>
        <Row label="Corner radius" hint={`${prefs.borderRadius}px`}>
          <input
            type="range"
            aria-label="Corner radius"
            min={0}
            max={20}
            step={2}
            value={prefs.borderRadius}
            onChange={(e) => setBorderRadius(Number(e.target.value))}
            className="h-2 w-32 cursor-pointer accent-primary"
          />
        </Row>
        <Row label="Animations">
          <Segmented
            aria-label="Animation level"
            options={ANIMATION_LEVEL_OPTIONS.map((o) => ({ value: o.value, label: o.label }))}
            value={prefs.animationLevel}
            onChange={(v) => setAnimationLevel(v as AnimationLevel)}
          />
        </Row>
        <Row label="Glass surfaces" hint="Translucent cards, sidebar and topbar">
          <Switch
            aria-label="Glassmorphism"
            checked={prefs.glassmorphism}
            onCheckedChange={setGlassmorphism}
          />
        </Row>
      </div>

      <Button type="button" variant="outline" size="sm" onClick={resetToDefault} className="w-full">
        <RotateCcw className="h-4 w-4" aria-hidden="true" /> Reset appearance
      </Button>
    </div>
  );
}

function ThemeCard({
  t,
  active,
  onSelect,
}: {
  t: { id: string; name: string; isDark: boolean; colors: { primary: string; secondary: string; background: string; surface: string; border: string; text: string } };
  active: boolean;
  onSelect: () => void;
}) {
  return (
    <button
      type="button"
      data-no-press=""
      onClick={onSelect}
      aria-pressed={active}
      title={t.name}
      className={cn(
        "group relative flex flex-col items-center gap-1.5 rounded-lg border-2 p-2 text-center outline-none transition-[color,background-color,border-color,box-shadow,transform] duration-200 hover:-translate-y-0.5 focus-visible:ring-[3px] focus-visible:ring-ring/50",
        active ? "border-primary shadow-xs" : "border-border hover:border-primary/40"
      )}
      style={{ backgroundColor: t.colors.surface }}
    >
      <span
        className="flex h-8 w-full items-center justify-center gap-1 rounded-md border"
        style={{ backgroundColor: t.colors.background, borderColor: t.colors.border }}
      >
        <span className="h-3.5 w-3.5 rounded-full" style={{ backgroundColor: t.colors.primary }} />
        <span className="h-3.5 w-3.5 rounded-full opacity-80" style={{ backgroundColor: t.colors.secondary }} />
      </span>
      <span className="max-w-full truncate text-2xs font-medium" style={{ color: t.colors.text }}>
        {t.name}
      </span>
      {active && (
        <span className="absolute right-1 top-1 flex h-4 w-4 items-center justify-center rounded-full bg-primary text-primary-foreground">
          <Check className="h-2.5 w-2.5" aria-hidden="true" />
        </span>
      )}
    </button>
  );
}
