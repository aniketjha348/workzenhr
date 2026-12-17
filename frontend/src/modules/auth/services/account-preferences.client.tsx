"use client";

// WorkZen HR - per-user account preferences (issue #49) shared by the tenant
// shell and the My Account page.
//
// Backend: GET/PUT /api/v1/auth/preferences ({ preferences: {theme} }).
// The shell applies the stored theme once per load (AccountPreferencesSync)
// so a preference saved on one device is honoured on the next sign-in
// anywhere; the account page writes changes explicitly.
import { useEffect, useRef, type ReactNode } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useTheme } from "next-themes";
import { api } from "@/shared/middleware/client-api.client";
import { I18nProvider, normalizeLocale, type SupportedLocale } from "@/shared/i18n";
import { useTenantSession } from "./session-store.client";

export interface AccountPreferencesPayload {
  preferences: Record<string, string>;
}

export const ACCOUNT_PREFERENCES_KEY = ["auth", "account-preferences"] as const;

export function useAccountPreferences(enabled = true) {
  return useQuery({
    queryKey: [...ACCOUNT_PREFERENCES_KEY],
    queryFn: () => api.get<AccountPreferencesPayload>("/api/v1/auth/preferences"),
    enabled,
    staleTime: 5 * 60_000,
  });
}

/** Persists a preference patch and refreshes the cached map. */
export function useUpdateAccountPreferences() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (patch: Record<string, string>) =>
      api.put<AccountPreferencesPayload>("/api/v1/auth/preferences", { preferences: patch }),
    onSuccess: (data) => qc.setQueryData([...ACCOUNT_PREFERENCES_KEY], data),
  });
}

/**
 * Applies the signed-in user's stored theme on load. Mounted once inside the
 * tenant shell (under ThemeProvider). Read-only: it never writes, so a quick
 * theme toggle elsewhere is not silently persisted over the account value.
 */
export function AccountPreferencesSync() {
  const session = useTenantSession();
  const { theme, setTheme } = useTheme();
  const prefsQ = useAccountPreferences(Boolean(session));
  const applied = useRef(false);

  useEffect(() => {
    if (applied.current || !prefsQ.data) return;
    applied.current = true;
    const stored = prefsQ.data.preferences.theme;
    if (stored && stored !== theme) setTheme(stored);
  }, [prefsQ.data, theme, setTheme]);

  return null;
}

/** The signed-in user's saved interface language (English until saved). */
export function usePreferredLocale(): SupportedLocale {
  const session = useTenantSession();
  const prefsQ = useAccountPreferences(Boolean(session));
  return normalizeLocale(prefsQ.data?.preferences.language);
}

/**
 * Wraps the tenant workspace in the i18n provider with the signed-in user's
 * saved language. Mounted by AppRoot around the /app surface only: the
 * platform console and the signed-out pages stay English by design
 * (#48 phase 1), and the preference itself is per user, not per device.
 */
export function TenantLocaleProvider({ children }: { children: ReactNode }) {
  const locale = usePreferredLocale();
  return <I18nProvider locale={locale}>{children}</I18nProvider>;
}
