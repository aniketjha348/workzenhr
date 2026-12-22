"use client";

// Platform settings — second tab group: tenant module feature flags,
// demo-request data retention and maintenance mode.
import { useState } from "react";
import type { PlatformSettingsSectionProps } from "./PlatformSettingsGeneralSections";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { MutButton } from "@/components/shared/MutButton";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { TabsContent } from "@/components/ui/tabs";

const MODULES: { key: string; label: string; description: string }[] = [
  { key: "attendance", label: "Attendance", description: "Shifts, check-in/out and corrections" },
  { key: "leave", label: "Leave", description: "Leave types, balances and requests" },
  { key: "payroll", label: "Payroll", description: "Payroll runs, rules and payslips" },
  { key: "recruitment", label: "Recruitment", description: "Job openings and candidate pipeline" },
  { key: "performance", label: "Performance", description: "Review cycles and goals" },
  { key: "documents", label: "Documents", description: "Employee document vault" },
  { key: "reports", label: "Reports", description: "Analytics and exports" },
];

export function ModulesSettingsSection({ settings, update, pendingTab, onSave, canEdit }: PlatformSettingsSectionProps) {
  const [confirmOpen, setConfirmOpen] = useState(false);
  const disabledNames = MODULES.filter((m) => settings.features[m.key] === false).map((m) => m.label);
  return (
    <>
    <TabsContent value="modules" className="mt-4">
      <Card className="shadow-xs">
        <CardHeader className="pb-4">
          <CardTitle as="h3" className="text-sm font-medium">Modules</CardTitle>
          <p className="mt-1 text-xs text-muted-foreground">
            Disabling a module hides it from all tenant workspaces. Existing data is preserved.
          </p>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2">
            {MODULES.map((m) => (
              <div key={m.key} className="flex items-center justify-between rounded-md border p-3">
                <div>
                  <p className="text-sm font-medium">{m.label}</p>
                  <p className="text-xs text-muted-foreground">{m.description}</p>
                </div>
                <Switch
                  checked={settings.features[m.key] ?? false}
                  onCheckedChange={(checked) => update({ features: { ...settings.features, [m.key]: checked } })}
                  aria-label={m.label}
                  disabled={!canEdit}
                />
              </div>
            ))}
          </div>
          <div className="flex items-center justify-between rounded-md border p-3">
            <div>
              <p className="text-sm font-medium">Email OTP sign-in</p>
              <p className="text-xs text-muted-foreground">
                When on, tenant users without an authenticator app get a 6-digit code by email as a
                second sign-in factor. Off by default; requires working email delivery.
              </p>
            </div>
            <Switch
              checked={settings.features.emailOtpLogin ?? false}
              onCheckedChange={(checked) =>
                update({ features: { ...settings.features, emailOtpLogin: checked } })
              }
              aria-label="Email OTP sign-in"
              disabled={!canEdit}
            />
          </div>
          <div className="flex justify-end border-t pt-4">
            <MutButton
              disabled={!canEdit}
              loading={pendingTab === "modules"}
              onClick={() => (disabledNames.length > 0 ? setConfirmOpen(true) : onSave("modules", { features: settings.features }))}
            >
              Save modules
            </MutButton>
          </div>
        </CardContent>
      </Card>
    </TabsContent>
    <ConfirmDialog
      open={confirmOpen}
      onOpenChange={(o) => !o && setConfirmOpen(false)}
      title="Disable modules for all tenants?"
      description={`These modules will be hidden from every tenant workspace: ${disabledNames.join(", ")}. Existing data is preserved.`}
      confirmLabel="Disable modules"
      destructive
      onConfirm={async () => onSave("modules", { features: settings.features })}
    />
    </>
  );
}

export function RetentionSettingsSection({ settings, update, pendingTab, onSave, canEdit }: PlatformSettingsSectionProps) {
  const [confirmOpen, setConfirmOpen] = useState(false);
  return (
    <>
    <TabsContent value="retention" className="mt-4">
      <Card className="shadow-xs">
        <CardHeader className="pb-4">
          <CardTitle as="h3" className="text-sm font-medium">Demo request retention</CardTitle>
          <p className="mt-1 text-xs text-muted-foreground">
            Processed demo leads (status CLOSED) older than the retention period are cleaned up by the daily
            background job. Active leads (NEW / CONTACTED), legal holds and already-anonymised rows are never
            touched. Every automatic operation is written to the platform audit log.
          </p>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="flex items-center justify-between rounded-md border p-3">
            <div>
              <p className="text-sm font-medium">Enable automatic retention</p>
              <p className="text-xs text-muted-foreground">Runs hourly with the daily-ops scheduler.</p>
            </div>
            <Switch
              checked={settings.demoRetention.enabled}
              onCheckedChange={(enabled) => update({ demoRetention: { ...settings.demoRetention, enabled } })}
              aria-label="Enable demo request retention"
              disabled={!canEdit}
            />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="grid gap-1.5">
              <Label htmlFor="set-retention-days">Retention period (days)</Label>
              <Input
                id="set-retention-days"
                type="number"
                min={30}
                max={3650}
                value={settings.demoRetention.retentionDays}
                onChange={(e) =>
                  update({ demoRetention: { ...settings.demoRetention, retentionDays: Number(e.target.value) || 0 } })
                }
                disabled={!canEdit}
              />
            </div>
            <div className="grid gap-1.5">
              <Label id="set-retention-mode-label">Action after the period</Label>
              <Select
                value={settings.demoRetention.mode}
                onValueChange={(mode) =>
                  update({ demoRetention: { ...settings.demoRetention, mode: mode as "ANONYMIZE" | "DELETE" } })
                }
                disabled={!canEdit}
              >
                <SelectTrigger aria-labelledby="set-retention-mode-label">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="ANONYMIZE">Anonymise PII (keep analytics)</SelectItem>
                  <SelectItem value="DELETE">Delete the record</SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>
          <div className="flex justify-end border-t pt-4">
            <MutButton
              disabled={!canEdit}
              loading={pendingTab === "retention"}
              onClick={() =>
                settings.demoRetention.mode === "DELETE"
                  ? setConfirmOpen(true)
                  : onSave("retention", { demoRetention: settings.demoRetention })
              }
            >
              Save retention policy
            </MutButton>
          </div>
        </CardContent>
      </Card>
    </TabsContent>
    <ConfirmDialog
      open={confirmOpen}
      onOpenChange={(o) => !o && setConfirmOpen(false)}
      title="Delete demo requests after retention?"
      description="Processed demo requests older than the retention period will be permanently deleted by the daily job. This cannot be undone."
      confirmLabel="Save retention policy"
      destructive
      onConfirm={async () => onSave("retention", { demoRetention: settings.demoRetention })}
    />
    </>
  );
}

export function MaintenanceSettingsSection({ settings, update, pendingTab, onSave, canEdit }: PlatformSettingsSectionProps) {
  const [confirmEnable, setConfirmEnable] = useState(false);
  return (
    <>
    <TabsContent value="maintenance" className="mt-4">
      <Card className="border-danger/25 bg-danger-subtle shadow-xs dark:border-danger/25 dark:bg-danger-subtle">
        <CardHeader className="pb-4">
          <CardTitle as="h3" className="text-sm font-medium text-danger dark:text-danger">Maintenance mode</CardTitle>
          <p className="mt-1 text-xs text-danger dark:text-danger">
            While enabled, all tenant workspaces show a maintenance page and tenant APIs are paused. The platform console stays available.
          </p>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="flex items-center justify-between rounded-md border border-danger/25 bg-card p-3 dark:border-danger/25">
            <div>
              <p className="text-sm font-medium">Enable maintenance mode</p>
              <p className="text-xs text-muted-foreground">Tenants are blocked until it is turned off.</p>
            </div>
            <Switch
              checked={settings.maintenance.enabled}
              onCheckedChange={(enabled) => update({ maintenance: { ...settings.maintenance, enabled } })}
              aria-label="Enable maintenance mode"
              disabled={!canEdit}
            />
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="set-maintenance-message">Message shown to tenants</Label>
            <textarea
              id="set-maintenance-message"
              value={settings.maintenance.message}
              onChange={(e) => update({ maintenance: { ...settings.maintenance, message: e.target.value } })}
              disabled={!canEdit}
              rows={3}
              className="flex w-full rounded-md border border-input bg-card px-3 py-2 text-sm shadow-xs outline-none placeholder:text-muted-foreground focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>
          <div className="flex justify-end border-t border-danger/25 pt-4 dark:border-danger/25">
            <MutButton
              variant="destructive"
              disabled={!canEdit}
              loading={pendingTab === "maintenance"}
              onClick={() =>
                settings.maintenance.enabled
                  ? setConfirmEnable(true)
                  : onSave("maintenance", { maintenance: settings.maintenance })
              }
            >
              {settings.maintenance.enabled ? "Enable & save" : "Save maintenance settings"}
            </MutButton>
          </div>
        </CardContent>
      </Card>
    </TabsContent>
    <ConfirmDialog
      open={confirmEnable}
      onOpenChange={(o) => !o && setConfirmEnable(false)}
      title="Enable maintenance mode?"
      description="All tenant workspaces will show the maintenance page and tenant APIs will be paused. The platform console stays available."
      confirmLabel="Enable maintenance mode"
      destructive
      onConfirm={async () => onSave("maintenance", { maintenance: settings.maintenance })}
    />
    </>
  );
}
