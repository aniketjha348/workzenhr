"use client";

// Branding (logo text + brand color) — extracted verbatim from
// `OrganizationTab` in `SettingsPage.tsx`; form state stays in the tab.
import type { Dispatch, SetStateAction } from "react";
import { Check, Palette } from "lucide-react";
import { DEFAULT_BRAND_COLORS } from "@/shared/constants/app-constants";
import { brandOnDark, brandOnLight } from "@/shared/utils/brand-color";
import { contrastRatio, deriveThemeColors } from "@/lib/theming/color-derivation";
import { cn } from "@/shared/utils/cn";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { OrganizationForm } from "./settings-types";

// Dark surface the app's `.dark` card sits on (tokens.css --card dark ≈ #121519).
const DARK_CARD_SURFACE = "#121519";

function AaCheck({ label, ratio }: { label: string; ratio: number | null }) {
  if (ratio === null) {
    return (
      <p className="text-xs text-muted-foreground">
        {label}: enter a valid hex colour to see contrast.
      </p>
    );
  }
  const pass = ratio >= 4.5;
  return (
    <p
      className={cn("flex items-center gap-1.5 text-xs", pass ? "text-success" : "text-danger")}
      role="status"
    >
      <span
        aria-hidden
        className={cn("inline-block h-2 w-2 rounded-full", pass ? "bg-success" : "bg-danger")}
      />
      {label}: {ratio.toFixed(1)}:1 {pass ? "passes AA" : "fails AA (needs 4.5:1)"}
    </p>
  );
}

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
  // AA-checked preview from the A7 theme engine: what tenants will actually
  // see after derivation (brandOnLight/brandOnDark re-check rounded hex).
  const lightVariant = brandOnLight(effectiveColor || "#3b82f6");
  const darkVariant = brandOnDark(effectiveColor || "#3b82f6");
  const derived = lightVariant ? deriveThemeColors(effectiveColor || "#3b82f6") : null;
  const lightRatio = lightVariant ? contrastRatio(lightVariant, "#ffffff") : null;
  const darkRatio = darkVariant ? contrastRatio(darkVariant, DARK_CARD_SURFACE) : null;
  return (
    <div className="space-y-3 border-t pt-4">
      <div className="flex items-center gap-2">
        <Palette className="h-4 w-4 text-primary-strong" />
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
              style={{ backgroundColor: brandOnLight(effectiveColor || "#3b82f6") ?? effectiveColor ?? "#3b82f6" }}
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

      {/* Derived-theme preview: the exact hex pairs the app applies, with
          AA contrast against each theme's surface. Text carries the result,
          so nothing relies on colour alone. */}
      <div className="rounded-lg border bg-muted/20 p-3" aria-label="Derived theme preview">
        <p className="mb-2 text-xs font-semibold">What will be applied</p>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1.5 rounded-md border bg-card p-3">
            <p className="text-xs font-medium text-muted-foreground">Light theme</p>
            <div className="flex items-center gap-2">
              <span
                aria-hidden
                className="inline-flex h-7 items-center rounded-md px-2.5 text-xs font-medium text-white"
                style={{ backgroundColor: lightVariant ?? "var(--primary)" }}
              >
                Primary
              </span>
              <code className="font-mono text-xs text-muted-foreground">{lightVariant ?? effectiveColor}</code>
            </div>
            <AaCheck label="On white" ratio={lightRatio} />
          </div>
          <div className="dark space-y-1.5 rounded-md border bg-card p-3">
            <p className="text-xs font-medium text-muted-foreground">Dark theme</p>
            <div className="flex items-center gap-2">
              <span
                aria-hidden
                className="inline-flex h-7 items-center rounded-md px-2.5 text-xs font-medium text-background"
                style={{ backgroundColor: darkVariant ?? "var(--primary)" }}
              >
                Primary
              </span>
              <code className="font-mono text-xs text-muted-foreground">{darkVariant ?? effectiveColor}</code>
            </div>
            <AaCheck label="On dark card" ratio={darkRatio} />
          </div>
        </div>
        {derived && (
          <p className="mt-2 text-xs text-muted-foreground">
            OKLCH tokens: <code className="font-mono">{derived.light}</code> · <code className="font-mono">{derived.dark}</code>
          </p>
        )}
        {!derived && (
          <p className="mt-2 text-xs text-danger" role="status">
            That colour cannot be parsed — the default emerald theme stays in effect.
          </p>
        )}
      </div>
    </div>
  );
}
