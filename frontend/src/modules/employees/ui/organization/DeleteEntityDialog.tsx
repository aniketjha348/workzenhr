"use client";

// Organization — confirm-delete dialog for organization entities.
// Extracted verbatim from `OrganizationPage.tsx` (behavior-preserving split).

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";
import type { OrgKind } from "./organization-types";


export function DeleteEntityDialog({
  target,
  onClose,
}: {
  target: { kind: OrgKind; id: string; name: string } | null;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const mutation = useMutation({
    mutationFn: () => api.del(`/api/v1/tenant/organization/${target!.kind}/${target!.id}`),
    onSuccess: () => {
      toast.success(`Deleted "${target!.name}"`);
      void qc.invalidateQueries({ queryKey: ["tenant", "organization"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "org-chart"] });
      onClose();
    },
    onError: (err: Error) => {
      if (err instanceof ApiClientError && err.code.endsWith("_IN_USE")) {
        const count = (err.details as { count?: number } | undefined)?.count;
        toast.error(count ? `${err.message} Reassign ${count} employee${count === 1 ? "" : "s"} before deleting.` : err.message);
        return;
      }
      toast.error(err.message);
    },
  });

  return (
    <ConfirmDialog
      open={Boolean(target)}
      onOpenChange={(o) => { if (!o) onClose(); }}
      title={`Delete "${target?.name ?? ""}"?`}
      description="This removes it from the organization. You can not undo this action."
      confirmLabel="Delete"
      destructive
      onConfirm={async () => {
        await mutation.mutateAsync();
      }}
    />
  );
}
