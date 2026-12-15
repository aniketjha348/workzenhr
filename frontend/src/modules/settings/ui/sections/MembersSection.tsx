"use client";

// Members table (Roles tab) — extracted verbatim from `RolesTab` in
// `SettingsPage.tsx`.
import { UserCog } from "lucide-react";
import { ROLE_LABELS } from "@/shared/constants/app-constants";
import { timeAgo } from "@/shared/utils/format";
import type { TenantUserDTO } from "@/modules/platform-admin/types";
import { DataTable } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

export function MembersSection({
  members,
  onChangeRole,
}: {
  members: TenantUserDTO[];
  onChangeRole: (member: TenantUserDTO) => void;
}) {
  return (
    <section className="space-y-3">
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-semibold">Members ({members.length})</h2>
      </div>
      <DataTable
        columns={[
          {
            key: "email",
            header: "User",
            render: (m) => (
              <div className="flex items-center gap-2.5">
                <UserAvatar name={m.employeeName ?? m.email} />
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium">{m.employeeName ?? m.email.split("@")[0]}</p>
                  <p className="truncate text-xs text-muted-foreground">{m.email}</p>
                </div>
              </div>
            ),
          },
          {
            key: "role",
            header: "Role",
            render: (m) =>
              m.role === "CUSTOM" ? (
                <Badge variant="outline" className="border-success/25 bg-success-subtle text-success dark:border-success/25 dark:bg-success-subtle dark:text-success">
                  {m.customRoleName ?? "Custom role"}
                </Badge>
              ) : (
                <Badge variant="outline" className="font-medium">{ROLE_LABELS[m.role] ?? m.role}</Badge>
              ),
          },
          { key: "status", header: "Status", render: (m) => <StatusBadge value={m.status} /> },
          { key: "lastLogin", header: "Last login", render: (m) => <span className="text-xs">{m.lastLoginAt ? timeAgo(m.lastLoginAt) : "Never"}</span> },
          {
            key: "actions",
            header: "",
            render: (m) =>
              m.role === "OWNER" ? (
                <span className="text-xs font-medium text-muted-foreground">Owner</span>
              ) : (
                <Button variant="outline" size="sm" onClick={() => onChangeRole(m)}>
                  <UserCog className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Change role
                </Button>
              ),
          },
        ]}
        rows={members}
        rowKey={(m) => m.id}
        emptyTitle="No members"
        compact
      />
    </section>
  );
}
