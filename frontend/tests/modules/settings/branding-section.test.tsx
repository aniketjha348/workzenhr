// G1 branding admin: derived-theme preview with AA contrast readout.
// Pins the A7-engine wiring into BrandingSection: the preview shows the
// exact light/dark hex variants the app applies, and each is labelled with
// its contrast ratio + AA verdict as TEXT (nothing relies on colour alone).
import { describe, expect, test } from "bun:test";
import { render } from "@testing-library/react";
import { BrandingSection } from "@/modules/settings/ui/sections/BrandingSection";
import type { OrganizationForm } from "@/modules/settings/ui/sections/settings-types";

const form = { name: "Acme", logoText: "AC", brandColor: "#1e40af", domain: "" } as unknown as OrganizationForm;
const noop = () => {};

function renderSection(effectiveColor: string, customColor = "") {
  return render(
    <BrandingSection
      form={form}
      setForm={noop}
      customColor={customColor}
      setCustomColor={noop}
      effectiveColor={effectiveColor}
      orgName="Acme Corp"
    />,
  );
}

describe("BrandingSection derived preview", () => {
  test("valid brand colour: shows light+dark variants with AA pass text", () => {
    const { container } = renderSection("#1e40af");
    const text = container.textContent ?? "";
    expect(text).toContain("What will be applied");
    expect(text).toContain("Light theme");
    expect(text).toContain("Dark theme");
    expect(text).toContain("passes AA");
    expect(text).not.toContain("fails AA");
    expect(text).toContain("OKLCH tokens:");
  });

  test("unparseable colour: honest fallback message, no OKLCH line", () => {
    const { container } = renderSection("not-a-colour");
    const text = container.textContent ?? "";
    expect(text).toContain("cannot be parsed");
    expect(text).not.toContain("OKLCH tokens:");
  });

  test("invalid custom hex input is flagged inline", () => {
    const { container } = renderSection("#1e40af", "#12");
    const text = container.textContent ?? "";
    expect(text).toContain("6-digit hex");
  });
});
