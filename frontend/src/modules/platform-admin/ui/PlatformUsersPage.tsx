"use client";

// Platform console users — directory, invite with temp-password handoff and
// per-user role / status / password actions.
import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { KeyRound, MoreHorizontal, Plus, ShieldBan, UserCog } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, fmtDateTime } from "@/shared/utils/format";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { PlatformUserDTO } from "@/modules/platform-admin/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { ChangeRoleDialog, CreateUserDialog, TempPasswordDialog } from "./PlatformUserDialogs";

const EMPTY_USERS: PlatformUserDTO[] = [];

function platformUserRowKey(u: PlatformUserDTO) {
  return u.id;
}

export default function PlatformUsersPage() {
  const queryClient = useQueryClient();
  const me = useSessionStore((s) => s.me);
  const [createOpen, setCreateOpen] = useState(false);
  const [roleUser, setRoleUser] = useState<PlatformUserDTO | null>(null);
  const [toggleUser, setToggleUser] = useState<PlatformUserDTO | null>(null);
  const [resetUser, setResetUser] = useState<PlatformUserDTO | null>(null);
  const [passwordInfo, setPasswordInfo] = useState<{ name: string; tempPassword: string } | null>(null);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "users"],
    queryFn: () => api.get<{ rows: PlatformUserDTO[] }>("/api/v1/platform/users"),
  });

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ["platform", "users"] });

  const resetMutation = useMutation({
    mutationFn: (id: string) => api.post<{ tempPassword: string }>(`/api/v1/platform/users/${id}/reset-password`),
    onSuccess: (res, id) => {
      const user = (data?.rows ?? []).find((u) => u.id === id);
      setPasswordInfo({ name: user?.name ?? "Platform user", tempPassword: res.tempPassword });
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const toggleStatusMutation = useMutation({
    mutationFn: (user: PlatformUserDTO) =>
      api.patch<{ user: PlatformUserDTO }>(`/api/v1/platform/users/${user.id}`, {
        status: user.status === "ACTIVE" ? "DISABLED" : "ACTIVE",
      }),
    onSuccess: (res) => {
      toast.success(res.user.status === "ACTIVE" ? "User enabled." : "User disabled.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const resetBusyId = resetMutation.isPending ? resetMutation.variables : null;

  // Primitive "you" flag for the columns memo (me identity is session-long;
  // the id itself never churns).
  const myUserId = me?.platform?.user.id ?? null;
  const myRole = me?.platform?.user.role ?? null;

  const columns = useMemo<Column<PlatformUserDTO>[]>(
    () => [
      {
        key: "name",
        header: "User",
        render: (u) => (
          <div className="min-w-0">
            <p className="truncate font-medium">
              {u.name}
              {myUserId === u.id && <span className="ml-1.5 text-xs font-normal text-muted-foreground">(you)</span>}
            </p>
            <p className="truncate text-xs text-muted-foreground">{u.email}</p>
          </div>
        ),
      },
      { key: "role", header: "Role", render: (u) => <StatusBadge value={u.role} /> },
      { key: "status", header: "Status", render: (u) => <StatusBadge value={u.status} /> },
      { key: "lastLoginAt", header: "Last login", render: (u) => <span className="whitespace-nowrap text-muted-foreground">{fmtDateTime(u.lastLoginAt)}</span> },
      { key: "createdAt", header: "Created", render: (u) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(u.createdAt)}</span> },
      {
        key: "actions",
        header: "",
        render: (u) =>
          // Self-row: no Change role / Reset / Disable (P3) — an operator must
          // not demote, reset or disable themselves from this list.
          u.id === myUserId ? null : (
            <div className="text-right">
              <DropdownMenu>
                <DropdownMenuTrigger asChild>
                  <Button variant="ghost" size="icon" data-compact="" className="h-8 w-8" aria-label={`Actions for ${u.name}`} onClick={(e) => e.stopPropagation()}>
                    <MoreHorizontal className="h-4 w-4" />
                  </Button>
                </DropdownMenuTrigger>
                <DropdownMenuContent align="end" className="w-48">
                  <DropdownMenuItem onClick={() => setRoleUser(u)}>
                    <UserCog className="mr-2 h-4 w-4" /> Change role
                  </DropdownMenuItem>
                  <DropdownMenuItem onClick={() => setResetUser(u)} disabled={resetBusyId === u.id}>
                    <KeyRound className="mr-2 h-4 w-4" /> Reset password
                  </DropdownMenuItem>
                  <DropdownMenuSeparator />
                  <DropdownMenuItem
                    onClick={() => setToggleUser(u)}
                    className={u.status === "ACTIVE" ? "text-danger focus:text-danger dark:text-danger" : undefined}
                  >
                    <ShieldBan className="mr-2 h-4 w-4" /> {u.status === "ACTIVE" ? "Disable" : "Enable"}
                  </DropdownMenuItem>
                </DropdownMenuContent>
              </DropdownMenu>
            </div>
          ),
      },
    ],
    [myUserId, resetBusyId, setResetUser, setRoleUser, setToggleUser]
  );

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  return (
    <>
      <PageHeader icon={UserCog} animate
        title="Platform users"
        description="Console operators who can access this administration area."
        actions={
          <Button onClick={() => setCreateOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> New user
          </Button>
        }
      />

      {error ? (
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable<PlatformUserDTO>
          columns={columns}
          rows={data?.rows ?? EMPTY_USERS}
          loading={isLoading}
          rowKey={platformUserRowKey}
          emptyTitle="No platform users"
          emptyDescription="Invite operators to help run the console."
        />
      )}

      <CreateUserDialog
        key={createOpen ? "create-open" : "create-closed"}
        open={createOpen}
        onOpenChange={setCreateOpen}
        onCreated={(name, tempPassword) => setPasswordInfo({ name, tempPassword })}
        onSaved={invalidate}
      />

      <ChangeRoleDialog key={roleUser?.id ?? "role-none"} user={roleUser} actorRole={myRole} onClose={() => setRoleUser(null)} onSaved={invalidate} />

      <ConfirmDialog
        open={!!toggleUser}
        onOpenChange={(o) => !o && setToggleUser(null)}
        title={toggleUser?.status === "ACTIVE" ? "Disable this user?" : "Enable this user?"}
        description={
          toggleUser?.status === "ACTIVE"
            ? `${toggleUser.name} will be signed out and blocked from the console until re-enabled.`
            : `${toggleUser?.name ?? ""} will regain console access with their existing role.`
        }
        confirmLabel={toggleUser?.status === "ACTIVE" ? "Disable user" : "Enable user"}
        destructive={toggleUser?.status === "ACTIVE"}
        onConfirm={async () => {
          if (toggleUser) await toggleStatusMutation.mutateAsync(toggleUser);
        }}
      />

      <ConfirmDialog
        open={!!resetUser}
        onOpenChange={(o) => !o && setResetUser(null)}
        title="Reset password?"
        description={`${resetUser?.name ?? ""}'s current password will stop working immediately. A new temporary password will be shown once — hand it over securely; they must change it at next sign-in.`}
        confirmLabel="Reset password"
        onConfirm={async () => {
          if (resetUser) await resetMutation.mutateAsync(resetUser.id);
        }}
      />

      <TempPasswordDialog key={passwordInfo?.tempPassword ?? "temp-none"} info={passwordInfo} onClose={() => setPasswordInfo(null)} />
    </>
  );
}
