"use client";

// Roles & permissions tab orchestration — moved from `SettingsPage.tsx`;
// members/custom/default sections and both dialogs are sibling components,
// while this file owns the roles query, dialog state, and delete mutation.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { TenantUserDTO } from "@/modules/platform-admin/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Skeleton as UiSkeleton } from "@/components/ui/skeleton";
import { ChangeRoleDialog } from "./ChangeRoleDialog";
import { CustomRolesSection } from "./CustomRolesSection";
import { DefaultRolesSection } from "./DefaultRolesSection";
import { MembersSection } from "./MembersSection";
import { RoleDialog } from "./RoleDialog";
import type { RolesPayload } from "./settings-types";

export function RolesTab() {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const rolesQ = useQuery({
    queryKey: ["tenant-roles"],
    queryFn: () => api.get<RolesPayload>("/api/v1/tenant/roles"),
  });

  const [roleDialog, setRoleDialog] = useState<{ open: boolean; role: RolesPayload["custom"][number] | null }>({ open: false, role: null });
  const [memberDialog, setMemberDialog] = useState<TenantUserDTO | null>(null);
  const [deleteRole, setDeleteRole] = useState<RolesPayload["custom"][number] | null>(null);

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/roles/${id}`),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["tenant-roles"] });
      toast.success("Custom role deleted.");
      setDeleteRole(null);
    },
    onError: (err: Error) => {
      // 409 ROLE_IN_USE — role still assigned to members.
      toast.error(err.message);
    },
  });

  if (rolesQ.error) return <InlineErrorMessage message={rolesQ.error.message} error={rolesQ.error} onRetry={() => void rolesQ.refetch()} />;
  if (rolesQ.isLoading) {
    return (
      <div className="space-y-4">
        <UiSkeleton className="h-64 w-full rounded-lg" />
        <UiSkeleton className="h-48 w-full rounded-lg" />
      </div>
    );
  }
  const data = rolesQ.data;
  if (!data) return null;

  return (
    <div className="space-y-6">
      <MembersSection members={data.members} onChangeRole={setMemberDialog} />

      <CustomRolesSection
        custom={data.custom}
        onNewRole={() => setRoleDialog({ open: true, role: null })}
        onEditRole={(role) => setRoleDialog({ open: true, role })}
        onDeleteRole={setDeleteRole}
      />

      <DefaultRolesSection defaults={data.defaults} />

      <RoleDialog
        key={roleDialog.open ? roleDialog.role?.id ?? "new" : "closed"}
        open={roleDialog.open}
        role={roleDialog.role}
        heldPermissions={permissions}
        onOpenChange={(open) => setRoleDialog((s) => ({ ...s, open }))}
      />

      {memberDialog && (
        <ChangeRoleDialog
          member={memberDialog}
          defaults={data.defaults}
          custom={data.custom}
          onClose={() => setMemberDialog(null)}
        />
      )}

      <ConfirmDialog
        open={!!deleteRole}
        onOpenChange={(open) => !open && setDeleteRole(null)}
        title={`Delete role "${deleteRole?.name ?? ""}"?`}
        description="Members assigned to it must be moved to another role first."
        confirmLabel="Delete role"
        destructive
        onConfirm={async () => {
          if (deleteRole) await deleteMutation.mutateAsync(deleteRole.id);
        }}
      />
    </div>
  );
}
