"use client";

// Per-kind in-app notification preferences (extracted from NotificationsPage
// so the inbox and My Account share one control - issue #49).
// Backend: GET/PUT /api/v1/tenant/notifications/preferences ({ prefs, kinds }).
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { Card, CardContent } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";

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

  if (prefsQ.isPending) return null;
  if (prefsQ.isError) return null;
  const { prefs, kinds } = prefsQ.data;

  return (
    <Card>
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
        <p className="text-xs text-muted-foreground">
          These toggles control in-app notifications only. Security messages (such as password
          resets) are always delivered and cannot be turned off.
        </p>
      </CardContent>
    </Card>
  );
}
