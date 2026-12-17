"use client";

// My account > Preferences (issue #49): only preferences the product can
// actually honour are shown. Theme is applied immediately and saved to the
// account (per user, server-side) so it follows the user across devices.

import { toast } from "sonner";
import { useTheme } from "next-themes";
import { Palette } from "lucide-react";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import {
  useAccountPreferences,
  useUpdateAccountPreferences,
} from "@/modules/auth/services/account-preferences.client";

const THEME_OPTIONS = [
  { value: "light", label: "Light" },
  { value: "dark", label: "Dark" },
  { value: "system", label: "System" },
];

export function AccountPreferencesSection() {
  const { theme, setTheme } = useTheme();
  const prefsQ = useAccountPreferences();
  const save = useUpdateAccountPreferences();

  const onChange = (value: string) => {
    // Apply immediately (this device), then persist to the account.
    setTheme(value);
    save.mutate(
      { theme: value },
      {
        onSuccess: () => toast.success("Preference saved to your account."),
        onError: (err) => toast.error(err.message),
      }
    );
  };

  return (
    <div className="grid gap-4 lg:max-w-4xl">
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-sm">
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
                  value={theme ?? "system"}
                  onChange={onChange}
                />
              </div>
              <p className="border-t pt-3 text-xs text-muted-foreground">
                Language and date-format preferences will appear here once those formats are
                supported.
              </p>
            </>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
