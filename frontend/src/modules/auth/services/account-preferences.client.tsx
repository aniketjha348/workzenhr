"use client";

// WorkZen HR - per-user account preferences (issue #49) shared by the tenant
// shell and the My Account page.
//
// Backend: GET/PUT /api/v1/auth/preferences ({ preferences: {theme} }).
// The shell applies the stored theme once per load (AccountPreferencesSync)
// so a preference saved on one device is honoured on the next sign-in
// anywhere; the account page writes changes explicitly.
import { useEffect, useRef } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useTheme } from "next-themes";
import { api } from "@/shared/middleware/client-api.client";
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
