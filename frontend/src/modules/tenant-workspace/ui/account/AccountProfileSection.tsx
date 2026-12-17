"use client";

// My account > Profile (issue #49): who you are, what you can change, and
// which details only HR can correct. Identity comes from the live session;
// employment details come from the ESS endpoint (same query key as My
// workspace, so it is cached, never duplicated state).

import { useQuery } from "@tanstack/react-query";
import { BadgeCheck, ContactRound } from "lucide-react";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Link } from "@/components/layout/router.client";
import { api } from "@/shared/middleware/client-api.client";
import { initials, statusLabel } from "@/shared/utils/format";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";

interface EssProfileSlice {
  profile: {
    employeeId: string;
    name: string;
    employeeCode: string;
    designation: string | null;
    department: string | null;
    joiningDate: string;
  } | null;
}

function Row({ label, value }: { label: string; value: string | null | undefined }) {
  return (
    <div className="grid gap-0.5 py-2.5 sm:grid-cols-[10rem_1fr] sm:gap-3">
      <dt className="text-sm text-muted-foreground">{label}</dt>
      <dd className="text-sm font-medium break-words">{value || "—"}</dd>
    </div>
  );
}

export function AccountProfileSection() {
  const session = useTenantSession();
  const permissions = usePermissions();
  const canAccessEss = hasPerm(permissions, "ess:access");
  const ess = useQuery({
    queryKey: ["tenant", "ess"],
    queryFn: () => api.get<EssProfileSlice>("/api/v1/tenant/ess"),
    enabled: canAccessEss,
    staleTime: 5 * 60_000,
  });

  const user = session?.user;
  const tenant = session?.tenant;
  const profile = ess.data?.profile ?? null;

  return (
    <div className="grid gap-4 lg:max-w-4xl">
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-sm">
            <BadgeCheck className="h-4 w-4 text-success" aria-hidden="true" />
            Your identity
          </CardTitle>
        </CardHeader>
        <CardContent>
          <div className="mb-3 flex items-center gap-3">
            <span
              className="flex h-12 w-12 shrink-0 items-center justify-center rounded-full bg-primary/10 text-base font-semibold text-primary"
              aria-hidden="true"
            >
              {initials(user?.name ?? user?.email)}
            </span>
            <div className="min-w-0">
              <p className="truncate text-base font-semibold">{user?.name}</p>
              <p className="truncate text-sm text-muted-foreground">{user?.email}</p>
            </div>
          </div>
          <dl className="divide-y">
            <Row label="Email" value={user?.email} />
            <Row label="Role" value={user?.role ? statusLabel(user.role) : null} />
            <Row label="Workspace" value={tenant?.name} />
          </dl>
          <p className="mt-3 text-xs text-muted-foreground">
            Your name, email and role are managed by your workspace HR team. Contact them to
            correct these details.
          </p>
        </CardContent>
      </Card>

      {canAccessEss && (
        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2 text-sm">
              <ContactRound className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
              Employment details
            </CardTitle>
          </CardHeader>
          <CardContent>
            {ess.isPending ? (
              <div className="space-y-2" role="status" aria-label="Loading employment details">
                <Skeleton className="h-5 w-3/4" />
                <Skeleton className="h-5 w-1/2" />
              </div>
            ) : ess.isError ? (
              <InlineErrorMessage
                message={ess.error.message}
                error={ess.error}
                onRetry={() => void ess.refetch()}
              />
            ) : !profile ? (
              <p className="text-sm text-muted-foreground">
                No employee record is linked to your login yet. Ask HR to link your account.
              </p>
            ) : (
              <>
                <dl className="divide-y">
                  <Row label="Employee code" value={profile.employeeCode} />
                  <Row label="Designation" value={profile.designation} />
                  <Row label="Department" value={profile.department} />
                  <Row
                    label="Joining date"
                    value={new Date(profile.joiningDate).toLocaleDateString("en-IN", {
                      day: "numeric",
                      month: "long",
                      year: "numeric",
                    })}
                  />
                </dl>
                <p className="mt-3 text-xs text-muted-foreground">
                  These are HR-managed records, not account settings.{" "}
                  <Link
                    to="/app/ess"
                    className="rounded-sm font-medium text-primary hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  >
                    Open My workspace
                  </Link>{" "}
                  to see your full employee profile.
                </p>
              </>
            )}
          </CardContent>
        </Card>
      )}
    </div>
  );
}
