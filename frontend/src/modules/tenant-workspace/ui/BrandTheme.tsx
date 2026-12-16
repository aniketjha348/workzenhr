"use client";

// Applies the tenant's brand colour to the workspace's theme tokens. Branding
// used to reach the login card and the payslip header only, so a tenant with a
// custom colour still worked inside an emerald product. The colour is derived
// to a WCAG-AA variant per theme (src/lib/theming/color-derivation.ts, built
// on src/shared/utils/brand-color.ts) and set as a CSS custom property, which
// `--primary` / `--ring` / `--sidebar-primary` fall back to in tokens.css.
//
// Primary-only themes keep the exact legacy values/behaviour (see the
// characterization test in tests/lib/theming/theme-engine.test.ts). The
// optional `accent` prop additionally sets --brand-accent /
// --brand-accent-dark; no tenant wire type carries an accent yet, so the
// only current caller (TenantApp) passes primary only.
import { useEffect } from "react";
import { computeCSSVariables } from "@/lib/theming/color-derivation";

export function BrandTheme({
  color,
  accent,
}: {
  color?: string | null;
  accent?: string | null;
}) {
  useEffect(() => {
    if (typeof document === "undefined") return;
    const vars = computeCSSVariables({ primary: color, accent });
    const entries = Object.entries(vars);
    if (entries.length === 0) return;

    const root = document.documentElement;
    const previous = entries.map(([name]) => root.style.getPropertyValue(name));
    entries.forEach(([name, value]) => root.style.setProperty(name, value));

    return () => {
      entries.forEach(([name], i) => {
        if (previous[i]) root.style.setProperty(name, previous[i]);
        else root.style.removeProperty(name);
      });
    };
  }, [color, accent]);

  return null;
}
