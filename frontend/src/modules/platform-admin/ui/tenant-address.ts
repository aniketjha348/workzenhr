import { BASE_DOMAIN, PUBLIC_BASE_DOMAIN_FALLBACK } from "@/config/base-domain";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";

/** Last-resort base domain used only when platform settings have not loaded. */
export const FALLBACK_BASE_DOMAIN = BASE_DOMAIN || PUBLIC_BASE_DOMAIN_FALLBACK;

/** Tenant sign-in address: `{slug}.{baseDomain}` (P6). */
export function tenantAddress(slug: string, baseDomain?: string | null): string {
  const domain = baseDomain?.trim();
  return `${slug}.${domain ? domain : FALLBACK_BASE_DOMAIN}`;
}

/**
 * Base domain from the cached `["platform","settings"]` query shared with
 * PlatformSettingsPage — no per-page endpoint. Undefined while absent so
 * `tenantAddress` falls back.
 */
export function useTenantBaseDomain(): string | undefined {
  const { data } = useQuery({
    queryKey: ["platform", "settings"],
    queryFn: () => api.get<{ settings: { baseDomain: string } }>("/api/v1/platform/settings"),
  });
  return data?.settings.baseDomain;
}
