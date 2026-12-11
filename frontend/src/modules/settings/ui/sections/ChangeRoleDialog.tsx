"use client";

// Change-member-role dialog — moved verbatim from `SettingsPage.tsx`.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { ROLE_LABELS } from "@/shared/constants/app-constants";
import type { TenantUserDTO } from "@/modules/platform-admin/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { RadioGroup, RadioGroupItem } from "@/components/ui/radio-group";
import type { RolesPayload } from "./settings-types";

export function ChangeRoleDialog({
  member,
  defaults,
  custom,
  onClose,
}: {
  member: TenantUserDTO;
  defaults: RolesPayload["defaults"];
  custom: RolesPayload["custom"];
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const assignableDefaults = defaults.filter((d) => d.role !== "OWNER");
  const [selection, setSelection] = useState<string>(() => {
    const current =
      member.role === "CUSTOM" && member.customRoleId ? `custom:${member.customRoleId}` : `default:${member.role}`;
    const options = [
      ...assignableDefaults.map((d) => `default:${d.role}`),
      ...custom.map((c) => `custom:${c.id}`),
    ];
    return options.includes(current) ? current : (options[0] ?? "");
  });

  const mutation = useMutation({
    mutationFn: () => {
      const [kind, id] = selection.split(":");
      return api.patch(`/api/v1/tenant/members/${member.id}/role`, kind === "custom" ? { customRoleId: id } : { role: id });
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["tenant-roles"] });
      toast.success(`Role updated for ${member.email}.`);
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Change role</DialogTitle>
          <DialogDescription>
            {member.employeeName ? `${member.employeeName} · ` : ""}
            {member.email} — currently {member.role === "CUSTOM" ? member.customRoleName ?? "custom role" : ROLE_LABELS[member.role] ?? member.role}.
          </DialogDescription>
        </DialogHeader>
        <RadioGroup value={selection} onValueChange={setSelection} className="gap-2">
          <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Default roles</p>
          {assignableDefaults.map((d) => (
            <label
              key={d.role}
              className="flex cursor-pointer items-start gap-2.5 rounded-lg border p-3 text-sm transition-colors has-[[data-state=checked]]:border-primary"
            >
              <RadioGroupItem value={`default:${d.role}`} className="mt-0.5" />
              <span>
                <span className="font-medium">{d.label}</span>
                <span className="block text-xs text-muted-foreground">
                  {d.permissions.includes("*") ? "All access" : `${d.permissions.length} permissions`}
                </span>
              </span>
            </label>
          ))}
          {custom.length > 0 && (
            <>
              <p className="pt-2 text-xs font-semibold uppercase tracking-wide text-muted-foreground">Custom roles</p>
              {custom.map((c) => (
                <label
                  key={c.id}
                  className="flex cursor-pointer items-start gap-2.5 rounded-lg border p-3 text-sm transition-colors has-[[data-state=checked]]:border-primary"
                >
                  <RadioGroupItem value={`custom:${c.id}`} className="mt-0.5" />
                  <span>
                    <span className="font-medium">{c.name}</span>
                    <span className="block text-xs text-muted-foreground">{c.permissions.length} permissions</span>
                  </span>
                </label>
              ))}
            </>
          )}
        </RadioGroup>
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!selection} onClick={() => mutation.mutate()}>Assign role</MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
