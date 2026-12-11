"use client";

// Applies the tenant's brand colour to the workspace's theme tokens. Branding
// used to reach the login card and the payslip header only, so a tenant with a
// custom colour still worked inside an emerald product. The colour is derived
// to a WCAG-AA variant per theme (src/shared/utils/brand-color.ts) and set as a
// CSS custom property, which `--primary` / `--ring` / `--sidebar-primary` fall
// back to in globals.css.
import { useEffect } from "react";
import { brandOnDark, brandOnLight } from "@/shared/utils/brand-color";

export function BrandTheme({ color }: { color?: string | null }) {
  useEffect(() => {
    if (!color || typeof document === "undefined") return;
    const light = brandOnLight(color);
    const dark = brandOnDark(color);
    if (!light || !dark) return;

    const root = document.documentElement;
    const vars = ["--brand-primary", "--brand-primary-dark"] as const;
    const previous = vars.map((name) => root.style.getPropertyValue(name));
    root.style.setProperty("--brand-primary", light);
    root.style.setProperty("--brand-primary-dark", dark);

    return () => {
      vars.forEach((name, i) => {
        if (previous[i]) root.style.setProperty(name, previous[i]);
        else root.style.removeProperty(name);
      });
    };
  }, [color]);

  return null;
}
