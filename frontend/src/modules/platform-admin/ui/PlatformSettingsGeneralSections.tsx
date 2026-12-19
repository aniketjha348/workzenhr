"use client";

// Platform settings — first tab group: branding & general, email delivery
// and notification preferences. Each tab saves its own slice.
import { MutButton } from "@/components/shared/MutButton";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { TabsContent } from "@/components/ui/tabs";

export interface PlatformSettingsShape {
  platformName: string;
  supportEmail: string;
  baseDomain: string;
  email: { driver: "console" | "smtp"; from: string; host?: string; port?: number };
  notifications: { leaveEmails: boolean; payrollEmails: boolean; weeklyDigest: boolean };
  features: Record<string, boolean>;
  maintenance: { enabled: boolean; message: string };
  demoRetention: { enabled: boolean; retentionDays: number; mode: "ANONYMIZE" | "DELETE" };
}

export type PlatformSettingsUpdate = (patch: Partial<PlatformSettingsShape>) => void;

export type PlatformSettingsSave = (tab: string, settings: Record<string, unknown>) => void;

export interface PlatformSettingsSectionProps {
  settings: PlatformSettingsShape;
  update: PlatformSettingsUpdate;
  pendingTab: string | undefined;
  onSave: PlatformSettingsSave;
  /** False for non-Super-Admins: every control and save action is disabled. */
  canEdit: boolean;
}

export function BrandingSettingsSection({ settings, update, pendingTab, onSave, canEdit }: PlatformSettingsSectionProps) {
  return (
    <TabsContent value="branding" className="mt-4">
      <Card className="shadow-xs">
        <CardHeader className="pb-4">
          <CardTitle as="h3" className="text-sm font-medium">Branding & general</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="grid gap-1.5">
              <Label htmlFor="set-platform-name">Platform name</Label>
              <Input
                id="set-platform-name"
                value={settings.platformName}
                onChange={(e) => update({ platformName: e.target.value })}
                placeholder="WorkZen HR"
                disabled={!canEdit}
              />
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="set-support-email">Support email</Label>
              <Input
                id="set-support-email"
                type="email"
                value={settings.supportEmail}
                onChange={(e) => update({ supportEmail: e.target.value })}
                placeholder="support@workzenhr.in"
                disabled={!canEdit}
              />
            </div>
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="set-base-domain">Base domain</Label>
            <Input
              id="set-base-domain"
              value={settings.baseDomain}
              onChange={(e) => update({ baseDomain: e.target.value })}
              placeholder="workzenhr.in"
              className="font-mono"
              disabled={!canEdit}
            />
            <p className="text-xs text-muted-foreground">Tenant workspaces are addressed as {"{slug}"}.{settings.baseDomain || "domain"}.</p>
          </div>
          <div className="flex justify-end border-t pt-4">
            <MutButton
              disabled={!canEdit}
              loading={pendingTab === "branding"}
              onClick={() =>
                onSave("branding", {
                  platformName: settings.platformName,
                  supportEmail: settings.supportEmail,
                  baseDomain: settings.baseDomain,
                })
              }
            >
              Save branding
            </MutButton>
          </div>
        </CardContent>
      </Card>
    </TabsContent>
  );
}

export function EmailSettingsSection({ settings, update, pendingTab, onSave, canEdit }: PlatformSettingsSectionProps) {
  return (
    <TabsContent value="email" className="mt-4">
      <Card className="shadow-xs">
        <CardHeader className="pb-4">
          <CardTitle as="h3" className="text-sm font-medium">Email delivery</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="grid gap-1.5">
              <Label id="set-email-driver-label">Driver</Label>
              <Select
                value={settings.email.driver}
                onValueChange={(driver) => update({ email: { ...settings.email, driver: driver as "console" | "smtp" } })}
                disabled={!canEdit}
              >
                <SelectTrigger id="set-email-driver" aria-labelledby="set-email-driver-label" className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="console">Console (log only)</SelectItem>
                  <SelectItem value="smtp">SMTP</SelectItem>
                </SelectContent>
              </Select>
              <p className="text-xs text-muted-foreground">
                {settings.email.driver === "console"
                  ? "Outbound email is written to the server log instead of being sent."
                  : "Outbound email is sent through your SMTP relay."}
              </p>
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="set-email-from">From address</Label>
              <Input
                id="set-email-from"
                type="email"
                value={settings.email.from}
                onChange={(e) => update({ email: { ...settings.email, from: e.target.value } })}
                placeholder="no-reply@workzenhr.in"
                disabled={!canEdit}
              />
            </div>
          </div>
          {settings.email.driver === "smtp" && (
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="grid gap-1.5">
                <Label htmlFor="set-email-host">SMTP host</Label>
                <Input
                  id="set-email-host"
                  value={settings.email.host ?? ""}
                  onChange={(e) => update({ email: { ...settings.email, host: e.target.value } })}
                  placeholder="smtp.workzenhr.in"
                  className="font-mono"
                  disabled={!canEdit}
                />
              </div>
              <div className="grid gap-1.5">
                <Label htmlFor="set-email-port">Port</Label>
                <Input
                  id="set-email-port"
                  type="number"
                  value={settings.email.port ?? 587}
                  onChange={(e) => update({ email: { ...settings.email, port: Number(e.target.value) || 587 } })}
                  className="w-36"
                  disabled={!canEdit}
                />
              </div>
            </div>
          )}
          <div className="flex justify-end border-t pt-4">
            <MutButton
              disabled={!canEdit}
              loading={pendingTab === "email"}
              onClick={() => onSave("email", { email: settings.email })}
            >
              Save email settings
            </MutButton>
          </div>
        </CardContent>
      </Card>
    </TabsContent>
  );
}

export function NotificationsSettingsSection({ settings, update, pendingTab, onSave, canEdit }: PlatformSettingsSectionProps) {
  return (
    <TabsContent value="notifications" className="mt-4">
      <Card className="shadow-xs">
        <CardHeader className="pb-4">
          <CardTitle as="h3" className="text-sm font-medium">Notifications</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {(
            [
              { key: "leaveEmails", label: "Leave request emails", description: "Notify approvers and employees about leave activity." },
              { key: "payrollEmails", label: "Payroll emails", description: "Send payslip notifications when a payroll run is paid." },
              { key: "weeklyDigest", label: "Weekly digest", description: "Platform summary emailed to the support inbox every Monday." },
            ] as const
          ).map((n) => (
            <div key={n.key} className="flex items-center justify-between rounded-md border p-3">
              <div>
                <p className="text-sm font-medium">{n.label}</p>
                <p className="text-xs text-muted-foreground">{n.description}</p>
              </div>
              <Switch
                checked={settings.notifications[n.key]}
                onCheckedChange={(checked) => update({ notifications: { ...settings.notifications, [n.key]: checked } })}
                aria-label={n.label}
                disabled={!canEdit}
              />
            </div>
          ))}
          <div className="flex justify-end border-t pt-4">
            <MutButton
              disabled={!canEdit}
              loading={pendingTab === "notifications"}
              onClick={() => onSave("notifications", { notifications: settings.notifications })}
            >
              Save notifications
            </MutButton>
          </div>
        </CardContent>
      </Card>
    </TabsContent>
  );
}
