import { brandOnLight } from "@/shared/utils/brand-color";

/**
 * Chip background darkened (via the shared brandOnLight helper) until white
 * initials on it reach WCAG AA (>=4.5:1) — pale tenant colours and the
 * `#3b82f6` default-primary fallback included (P7).
 */
export function tenantLogoChipBackground(brandColor: string): string {
  return brandOnLight(brandColor || "#3b82f6") ?? (brandColor || "#3b82f6");
}

/** Small square logo chip in the tenant's brand color (deduped, P7). */
export function TenantLogoChip({
  logoText,
  name,
  brandColor,
  className = "h-8 w-8 rounded-md text-xs",
}: {
  logoText: string | null;
  name: string;
  brandColor: string;
  className?: string;
}) {
  const label = logoText || name.slice(0, 2).toUpperCase();
  return (
    <span
      className={`flex shrink-0 items-center justify-center font-bold text-white ${className}`}
      style={{ backgroundColor: tenantLogoChipBackground(brandColor) }}
    >
      {label}
    </span>
  );
}
