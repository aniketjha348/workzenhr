"use client";

// My account > Preferences (issue #49): only preferences the product can
// actually honour are shown. Theme is applied immediately and saved to the
// account (per user, server-side) so it follows the user across devices.

import { toast } from "sonner";
import { Palette } from "lucide-react";
import { useAppearance } from "@/components/providers/AppearanceProvider";
import { AppearanceControls } from "@/components/shared/AppearanceControls";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import {
  useAccountPreferences,
  useUpdateAccountPreferences,
} from "@/modules/auth/services/account-preferences.client";
import { normalizeLocale, useI18n } from "@/shared/i18n";

const THEME_OPTIONS = [
  { value: "light", label: "Light" },
  { value: "dark", label: "Dark" },
  { value: "system", label: "System" },
];

export function AccountPreferencesSection() {
  const { preferences, setThemeMode } = useAppearance();
  const { t } = useI18n();
  const prefsQ = useAccountPreferences();
  const save = useUpdateAccountPreferences();
  const language = normalizeLocale(prefsQ.data?.preferences.language);

  const onChange = (value: string) => {
    // Apply immediately (this device), then persist to the account.
    setThemeMode(value as "light" | "dark" | "system");
    save.mutate(
      { theme: value },
      {
        onSuccess: () => toast.success("Preference saved to your account."),
        onError: (err) => toast.error(err.message),
      }
    );
  };

  const onLanguageChange = (value: string) => {
    save.mutate(
      { language: value },
      {
        onSuccess: () => toast.success("Language preference saved."),
        onError: (err) => toast.error(err.message),
      }
    );
  };

  return (
    <div className="grid gap-4 lg:max-w-4xl">
      <Card>
        <CardHeader>
          <CardTitle as="h3" className="flex items-center gap-2 text-sm">
            <Palette className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            Appearance
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {prefsQ.isPending ? (
            <div className="space-y-2" role="status" aria-label="Loading preferences">
              <Skeleton className="h-5 w-40" />
              <Skeleton className="h-9 w-56" />
            </div>
          ) : prefsQ.isError ? (
            <InlineErrorMessage
              message={prefsQ.error.message}
              error={prefsQ.error}
              onRetry={() => void prefsQ.refetch()}
            />
          ) : (
            <>
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <p className="text-sm font-medium">Theme</p>
                  <p className="text-xs text-muted-foreground">
                    Saved to your account and applied when you sign in on any device.
                  </p>
                </div>
                <Segmented
                  aria-label="Theme"
                  options={THEME_OPTIONS}
                  value={preferences.themeMode}
                  onChange={onChange}
                />
              </div>
              <div className="flex flex-wrap items-center justify-between gap-3 border-t pt-3">
                <div>
                  <p className="text-sm font-medium">{t("prefs.language.title")}</p>
                  <p className="text-xs text-muted-foreground">{t("prefs.language.description")}</p>
                </div>
                <Segmented
                  aria-label={t("prefs.language.title")}
                  options={[
                    { value: "en", label: t("prefs.language.english") },
                    { value: "hi", label: t("prefs.language.hindi") },
                  ]}
                  value={language}
                  onChange={onLanguageChange}
                />
              </div>
              <div className="border-t pt-4">
                <AppearanceControls showMode={false} />
              </div>
              <p className="border-t pt-3 text-xs text-muted-foreground">
                Date-format preferences will appear here once those formats are supported.
              </p>
            </>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
