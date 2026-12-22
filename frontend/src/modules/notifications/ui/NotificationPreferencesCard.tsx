"use client";

// Per-kind in-app notification preferences (extracted from NotificationsPage
// so the inbox and My Account share one control - issue #49).
// Backend: GET/PUT /api/v1/tenant/notifications/preferences ({ prefs, kinds }).
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { Card, CardContent } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";

export const KIND_LABELS: Record<string, string> = {
  INFO: "General",
  LEAVE: "Leave",
  PAYROLL: "Payroll",
  RECRUITMENT: "Recruitment",
  PERFORMANCE: "Performance",
  SYSTEM: "System",
  ANNOUNCEMENT: "Announcements",
  ATTENDANCE: "Attendance",
  DOCUMENT: "Documents",
};

export interface NotificationPreferences {
  prefs: Record<string, boolean>;
  kinds: string[];
}

export function NotificationPreferencesCard({ description }: { description?: string }) {
  const qc = useQueryClient();
  const prefsQ = useQuery({
    queryKey: ["notifications", "preferences"],
    queryFn: () => api.get<NotificationPreferences>("/api/v1/tenant/notifications/preferences"),
  });

  const save = useMutation({
    mutationFn: (prefs: Record<string, boolean>) =>
      api.put("/api/v1/tenant/notifications/preferences", { prefs }),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ["notifications", "preferences"] }),
    onError: (err: Error) => toast.error(err.message),
  });

  // Issue #57: neither state may render nothing — a blank section looks like
  // the feature vanished, and a failed fetch needs an explanation plus retry.
  if (prefsQ.isPending) {
    return (
      <Card className="p-0">
        <CardContent className="space-y-4 p-5">
          <div className="space-y-2">
            <Skeleton className="h-5 w-44" />
            <Skeleton className="h-4 w-80 max-w-full" />
          </div>
          <output aria-busy="true" aria-label="Loading notification preferences" className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {[0, 1, 2, 3, 4, 5].map((i) => (
              <Skeleton key={i} className="h-[52px] rounded-md" />
            ))}
          </output>
        </CardContent>
      </Card>
    );
  }
  if (prefsQ.isError) {
    return (
      <Card className="p-0">
        <CardContent className="p-5">
          <InlineErrorMessage
            message="Notification preferences"
            error={prefsQ.error}
            onRetry={() => void prefsQ.refetch()}
          />
        </CardContent>
      </Card>
    );
  }
  const { prefs, kinds } = prefsQ.data;

  return (
    <Card className="p-0">
      <CardContent className="space-y-4 p-5">
        <div>
          <h2 className="text-sm font-semibold">Notification preferences</h2>
          <p className="text-sm text-muted-foreground">
            {description ??
              "Choose which kinds of in-app notifications you want to receive. Email delivery is not yet configured."}
          </p>
        </div>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {kinds.map((kind) => (
            <div key={kind} className="flex items-center justify-between gap-3 rounded-md border p-3">
              <Label htmlFor={`pref-${kind}`}>{KIND_LABELS[kind] ?? kind}</Label>
              <Switch
                id={`pref-${kind}`}
                checked={prefs[kind] !== false}
                disabled={save.isPending}
                onCheckedChange={(checked) => save.mutate({ ...prefs, [kind]: checked })}
              />
            </div>
          ))}
        </div>
        <div className="flex items-center justify-between gap-3 rounded-md border p-3">
          <div>
            <Label htmlFor="pref-daily-digest">Daily digest</Label>
            <p className="text-xs text-muted-foreground">
              Reserved for a future daily summary email. Your preference is saved now; email
              delivery is not configured yet.
            </p>
          </div>
          <Switch
            id="pref-daily-digest"
            checked={prefs.DAILY_DIGEST === true}
            disabled={save.isPending}
            onCheckedChange={(checked) => save.mutate({ ...prefs, DAILY_DIGEST: checked })}
          />
        </div>
        <p className="text-xs text-muted-foreground">
          These toggles control in-app notifications only. Security messages (such as password
          resets) are always delivered and cannot be turned off.
        </p>
      </CardContent>
    </Card>
  );
}
