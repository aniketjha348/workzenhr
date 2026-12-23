"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Boxes, Check, Loader2, RotateCcw, Save, ShieldCheck } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { TenantDTO } from "@/modules/platform-admin/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/shared/utils/cn";

const PLATFORM_MODULES = [
  { key: "attendance", label: "Attendance & Shifts", desc: "Clock-in, WFH, shifts, holidays & biometric" },
  { key: "leave", label: "Leave Management", desc: "Leave balances, approvals & team calendar" },
  { key: "payroll", label: "Payroll & Compliance", desc: "Runs, payslips, TDS, loans & contractors" },
  { key: "recruitment", label: "Recruitment & ATS", desc: "Openings, pipeline, requisitions & interviews" },
  { key: "performance", label: "Performance", desc: "Goals, reviews, cycles & PIPs" },
  { key: "documents", label: "Documents & Vault", desc: "Employee files, policies & lifecycle" },
  { key: "reports", label: "Reports & Analytics", desc: "Library, builder, saved & audit exports" },
] as const;

interface FeatureOverridesResponse {
  features: Record<string, boolean>;
}

function setsEqual(a: Set<string>, b: Set<string>): boolean {
  if (a.size !== b.size) return false;
  for (const item of a) {
    if (!b.has(item)) return false;
  }
  return true;
}

export function TenantModulesModal({
  tenant,
  canEdit,
  onClose,
}: {
  tenant: TenantDTO | null;
  canEdit: boolean;
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const tenantId = tenant?.id ?? "";
  const [draftDisabled, setDraftDisabled] = useState<Set<string> | null>(null);
  const [confirmResetOpen, setConfirmResetOpen] = useState(false);

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["platform", "tenant-feature-overrides", tenantId],
    queryFn: ({ signal }) =>
      api.get<FeatureOverridesResponse>(`/api/v1/platform/tenants/${tenantId}/feature-overrides`, signal),
    enabled: Boolean(tenantId),
  });

  const serverDisabled = useMemo(() => {
    const off = new Set<string>();
    for (const [k, v] of Object.entries(data?.features ?? {})) {
      if (v === false) off.add(k);
    }
    return off;
  }, [data]);

  const disabledKeys = draftDisabled ?? serverDisabled;
  const loaded = !isLoading && !isError && Boolean(data);
  const isDirty = loaded && !setsEqual(disabledKeys, serverDisabled);

  const mutation = useMutation({
    mutationFn: (features: Record<string, boolean>) =>
      api.patch<FeatureOverridesResponse>(`/api/v1/platform/tenants/${tenantId}/feature-overrides`, { features }),
    onSuccess: () => {
      toast.success(`Module overrides saved for ${tenant?.name ?? "tenant"}`);
      setDraftDisabled(null);
      setConfirmResetOpen(false);
      void queryClient.invalidateQueries({ queryKey: ["platform", "tenant-feature-overrides", tenantId] });
      onClose();
    },
    onError: (err: Error) => toast.error(err.message || "Failed to save module overrides"),
  });

  const toggle = (key: string) => {
    if (!canEdit || !loaded) return;
    setDraftDisabled((prev) => {
      const next = new Set(prev ?? serverDisabled);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });
  };

  const handleSave = () => {
    if (!loaded || !isDirty) return;
    const features: Record<string, boolean> = {};
    for (const key of disabledKeys) features[key] = false;
    mutation.mutate(features);
  };

  const handleClose = () => {
    setDraftDisabled(null);
    setConfirmResetOpen(false);
    onClose();
  };

  const enabledCount = PLATFORM_MODULES.length - disabledKeys.size;

  return (
    <>
      <Dialog open={Boolean(tenant)} onOpenChange={(open) => { if (!open) handleClose(); }}>
        <DialogContent className="sm:max-w-lg">
          <DialogHeader>
            <DialogTitle className="flex items-center gap-2 text-sm">
              <Boxes className="h-4 w-4 text-primary-strong" aria-hidden="true" />
              Modules — {tenant?.name ?? ""}
            </DialogTitle>
            <DialogDescription className="text-xs">
              Narrow which workspace modules this tenant can access. Overrides cannot re-enable globally disabled modules.
            </DialogDescription>
          </DialogHeader>

          {isLoading ? (
            <div role="status" className="flex items-center justify-center py-8">
              <Loader2 className="h-5 w-5 animate-spin text-primary-strong" aria-hidden="true" />
              <span className="sr-only">Loading module overrides…</span>
            </div>
          ) : isError || !data ? (
            <div className="space-y-2 py-6 text-center">
              <p role="alert" className="text-xs text-danger">Could not load module overrides.</p>
              <Button variant="outline" size="sm" onClick={() => void refetch()}>Retry</Button>
            </div>
          ) : (
            <div className="space-y-2.5">
              <div className="flex items-center justify-between rounded-lg border border-border bg-muted/40 px-3 py-2 text-xs">
                <span className="flex items-center gap-1.5 font-medium text-foreground">
                  <ShieldCheck className="h-3.5 w-3.5 text-primary-strong" aria-hidden="true" />
                  {disabledKeys.size === 0 ? "Following plan & global defaults" : "Custom module restrictions"}
                </span>
                <Badge variant="outline">{enabledCount}/{PLATFORM_MODULES.length} on</Badge>
              </div>

              <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                {PLATFORM_MODULES.map((m) => {
                  const enabled = !disabledKeys.has(m.key);
                  return (
                    <button
                      key={m.key}
                      type="button"
                      disabled={!canEdit}
                      aria-pressed={enabled}
                      onClick={() => toggle(m.key)}
                      className={cn(
                        "flex items-start gap-2 rounded-lg border p-2.5 text-left transition-[color,background-color,border-color] outline-none focus-visible:ring-2 focus-visible:ring-ring",
                        enabled
                          ? "border-primary/40 bg-primary/5"
                          : "border-border bg-card opacity-75",
                        canEdit && "cursor-pointer hover:border-primary/50"
                      )}
                    >
                      <span
                        className={cn(
                          "mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded border",
                          enabled ? "border-primary bg-primary text-primary-foreground" : "border-border bg-background"
                        )}
                      >
                        {enabled && <Check className="h-2.5 w-2.5" aria-hidden="true" />}
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-xs font-semibold text-foreground">{m.label}</span>
                        <span className="block truncate text-2xs text-muted-foreground">{m.desc}</span>
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          <DialogFooter className="gap-1.5 sm:justify-between">
            {canEdit ? (
              <Button
                variant="ghost"
                size="sm"
                onClick={() => setConfirmResetOpen(true)}
                disabled={!loaded || mutation.isPending || serverDisabled.size === 0}
              >
                <RotateCcw className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Reset defaults
              </Button>
            ) : (
              <span />
            )}
            <div className="flex items-center gap-1.5">
              <Button variant="outline" size="sm" onClick={handleClose}>Close</Button>
              {canEdit && (
                <Button size="sm" onClick={handleSave} disabled={!loaded || !isDirty} loading={mutation.isPending}>
                  <Save className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Save
                </Button>
              )}
            </div>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={confirmResetOpen}
        onOpenChange={setConfirmResetOpen}
        title="Reset module overrides?"
        description={`This removes all custom module restrictions for ${tenant?.name ?? "this tenant"} so it follows plan and global defaults again.`}
        confirmLabel="Reset defaults"
        destructive
        onConfirm={async () => { await mutation.mutateAsync({}); }}
      />
    </>
  );
}
