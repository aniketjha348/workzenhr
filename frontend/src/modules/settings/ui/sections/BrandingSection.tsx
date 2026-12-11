"use client";

// Branding (logo text + brand color) — extracted verbatim from
// `OrganizationTab` in `SettingsPage.tsx`; form state stays in the tab.
import type { Dispatch, SetStateAction } from "react";
import { Check, Palette } from "lucide-react";
import { DEFAULT_BRAND_COLORS } from "@/shared/constants/app-constants";
import { brandOnLight } from "@/shared/utils/brand-color";
import { cn } from "@/shared/utils/cn";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { OrganizationForm } from "./settings-types";

export function BrandingSection({
  form,
  setForm,
  customColor,
  setCustomColor,
  effectiveColor,
  orgName,
}: {
  form: OrganizationForm;
  setForm: Dispatch<SetStateAction<OrganizationForm>>;
  customColor: string;
  setCustomColor: Dispatch<SetStateAction<string>>;
  effectiveColor: string;
  orgName: string;
}) {
  const customColorInvalid = customColor.trim() !== "" && !/^#[0-9a-fA-F]{6}$/.test(customColor.trim());
  return (
    <div className="space-y-3 border-t pt-4">
      <div className="flex items-center gap-2">
        <Palette className="h-4 w-4 text-primary" />
        <p className="text-sm font-semibold">Branding</p>
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor="org-settings-logo-text">Logo text (1–3 characters)</Label>
          <Input id="org-settings-logo-text"
            value={form.logoText}
            maxLength={3}
            onChange={(e) => setForm((f) => ({ ...f, logoText: e.target.value.toUpperCase() }))}
            placeholder="e.g. AI"
          />
          <div className="flex items-center gap-2 pt-1">
            <div
              className="flex h-8 w-8 items-center justify-center rounded-lg text-xs font-bold text-white"
              style={{ backgroundColor: brandOnLight(effectiveColor || "#059669") ?? effectiveColor ?? "#059669" }}
            >
              {(form.logoText || orgName.slice(0, 2)).slice(0, 3)}
            </div>
            <p className="text-xs text-muted-foreground">Preview — updates the sidebar instantly after saving.</p>
          </div>
        </div>
        <div className="space-y-1.5">
          <Label id="org-settings-brand-color-label">Brand color</Label>
          <div role="group" aria-labelledby="org-settings-brand-color-label" className="flex flex-wrap items-center gap-2">
            {DEFAULT_BRAND_COLORS.map((c) => (
              <button
                key={c}
                type="button"
                aria-label={`Use ${c}`}
                onClick={() => {
                  setForm((f) => ({ ...f, brandColor: c }));
                  setCustomColor("");
                }}
                className={cn(
                  "flex h-8 w-8 items-center justify-center rounded-full border-2 transition-transform hover:scale-110",
                  effectiveColor === c ? "border-foreground" : "border-transparent"
                )}
                style={{ backgroundColor: brandOnLight(c) ?? c }}
              >
                {effectiveColor === c && <Check className="h-4 w-4 text-white" />}
              </button>
            ))}
            <Input
              value={customColor}
              onChange={(e) => setCustomColor(e.target.value)}
              placeholder="#0ea5e9"
              className="h-8 w-28 font-mono text-xs"
              aria-label="Custom brand color"
              aria-invalid={customColorInvalid || undefined}
              aria-describedby="org-settings-custom-color-hint"
            />
            <p
              id="org-settings-custom-color-hint"
              className={customColorInvalid ? "w-full text-xs text-danger" : "w-full text-xs text-muted-foreground"}
            >
              6-digit hex, e.g. #0ea5e9
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}
