"use client";

// Organization — confirm-delete dialog for organization entities.
// Extracted verbatim from `OrganizationPage.tsx` (behavior-preserving split).

import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { useDeleteOrgEntity } from "@/modules/employees/services/employee-queries";
import type { OrgKind } from "./organization-types";


export function DeleteEntityDialog({
  target,
  onClose,
}: {
  target: { kind: OrgKind; id: string; name: string } | null;
  onClose: () => void;
}) {
  const mutation = useDeleteOrgEntity({ onSuccess: onClose });

  return (
    <ConfirmDialog
      open={Boolean(target)}
      onOpenChange={(o) => { if (!o) onClose(); }}
      title={`Delete "${target?.name ?? ""}"?`}
      description="This removes it from the organization. You can not undo this action."
      confirmLabel="Delete"
      destructive
      onConfirm={async () => {
        if (target) await mutation.mutateAsync(target);
      }}
    />
  );
}
