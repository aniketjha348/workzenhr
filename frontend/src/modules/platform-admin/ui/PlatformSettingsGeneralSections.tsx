"use client";

// Platform settings — first tab: branding & general. Saves its own slice.
import { MutButton } from "@/components/shared/MutButton";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { TabsContent } from "@/components/ui/tabs";

export interface PlatformSettingsShape {
  platformName: string;
  supportEmail: string;
  baseDomain: string;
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
