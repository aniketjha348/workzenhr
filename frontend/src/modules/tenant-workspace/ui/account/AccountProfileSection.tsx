"use client";

// My account > Profile (#49, #62 mobile Me/Profile hub): a mobile-first
// identity header plus grouped sections that make the ownership of each
// field explicit — "Editable by you" links (sign-in security, preferences,
// notification settings) versus HR-managed employee data, which offers a
// request-to-HR path (Helpdesk ticket when the user may raise one, otherwise
// a clear "contact HR" note) instead of a dead edit control. No photo upload
// control is shown: there is no secure profile-photo upload/read API yet,
// and no completeness score because the product has no defined model.

import { BadgeCheck, Briefcase, FileText, LockKeyhole, LifeBuoy, Settings2, SlidersHorizontal, Wallet } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { CopyButton } from "@/components/shared/CopyButton";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { navigate } from "@/components/layout/router.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { statusLabel } from "@/shared/utils/format";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { useEssSummary } from "@/modules/employees/services/employee-ess-queries";
import type { AccountTabKey } from "./AccountPage";

function Row({
  label,
  value,
  managed,
  copy,
}: {
  label: string;
  value: string | null | undefined;
  managed?: "hr" | "you";
  copy?: { text: string; label: string };
}) {
  return (
    <div className="grid gap-0.5 py-2.5 sm:grid-cols-[10rem_1fr_auto] sm:items-center sm:gap-3">
      <dt className="text-sm text-muted-foreground">{label}</dt>
      <dd className="flex min-w-0 items-center gap-1 text-sm font-medium">
        <span className="break-words">{value || "—"}</span>
        {copy && <CopyButton text={copy.text} label={copy.label} />}
      </dd>
      {managed && (
        <dd className="justify-self-start sm:justify-self-end">
          <Badge variant={managed === "hr" ? "secondary" : "outline"} className="text-2xs">
            {managed === "hr" ? "HR managed" : "You can edit"}
          </Badge>
        </dd>
      )}
    </div>
  );
}

export function AccountProfileSection({
  onOpenTab,
}: {
  /** Switches the My account tab (keeps security/preferences one tap away). */
  onOpenTab?: (tab: AccountTabKey) => void;
}) {
  const session = useTenantSession();
  const permissions = usePermissions();
  const canAccessEss = hasPerm(permissions, "ess:access");
  const ess = useEssSummary({ enabled: canAccessEss });

  const user = session?.user;
  const tenant = session?.tenant;
  const features = tenant?.features ?? {};
  const planModules = session?.planModules ?? [];
  const profile = ess.data?.profile ?? null;

  const canRaiseTicket = hasPerm(permissions, "helpdesk:request");
  const documentsOn = features.documents !== false && planModules.includes("documents");
  const payrollOn = features.payroll !== false && planModules.includes("payroll");

  const requestChange = () => {
    if (canRaiseTicket) navigate("/app/helpdesk?action=new");
  };

  return (
    <div className="grid gap-4 lg:max-w-4xl">
      {/* Identity header: avatar/name/designation/department/employee code. */}
      <Card>
        <CardContent className="flex flex-col gap-4 p-4 sm:flex-row sm:items-center sm:p-5">
          <UserAvatar name={user?.name ?? user?.email} className="h-16 w-16 text-lg" />
          <div className="min-w-0 flex-1">
            <p className="truncate text-lg font-semibold">{user?.name ?? profile?.name ?? "—"}</p>
            <p className="truncate text-sm text-muted-foreground">
              {[profile?.designation, profile?.department].filter(Boolean).join(" · ") || statusLabel(user?.role ?? "") || "Member"}
            </p>
            <div className="mt-2 flex flex-wrap items-center gap-1.5">
              {profile?.employeeCode && (
                <span className="inline-flex items-center gap-0.5">
                  <Badge variant="outline" className="font-mono text-2xs">{profile.employeeCode}</Badge>
                  <CopyButton text={profile.employeeCode} label="employee code" />
                </span>
              )}
              {tenant?.name && <Badge variant="outline" className="text-2xs">{tenant.name}</Badge>}
              {user?.role && <Badge variant="outline" className="text-2xs">{statusLabel(user.role)}</Badge>}
            </div>
          </div>
        </CardContent>
      </Card>

      {/* Editable by you: one-tap access to security, preferences, notifications. */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle as="h3" className="flex items-center gap-2 text-sm">
            <SlidersHorizontal className="h-4 w-4 text-primary-strong" aria-hidden="true" />
            Editable by you
          </CardTitle>
        </CardHeader>
        <CardContent className="grid gap-2 sm:grid-cols-3">
          <Button
            type="button"
            variant="outline"
            className="h-auto justify-start gap-2 py-3"
            onClick={() => onOpenTab?.("security")}
          >
            <LockKeyhole className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            <span className="text-left">
              <span className="block text-sm font-medium">Sign-in &amp; security</span>
              <span className="block text-2xs text-muted-foreground">Password, MFA</span>
            </span>
          </Button>
          <Button
            type="button"
            variant="outline"
            className="h-auto justify-start gap-2 py-3"
            onClick={() => onOpenTab?.("preferences")}
          >
            <Settings2 className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            <span className="text-left">
              <span className="block text-sm font-medium">Preferences</span>
              <span className="block text-2xs text-muted-foreground">Theme, language</span>
            </span>
          </Button>
          <Button
            type="button"
            variant="outline"
            className="h-auto justify-start gap-2 py-3"
            onClick={() => onOpenTab?.("notifications")}
          >
            <BadgeCheck className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            <span className="text-left">
              <span className="block text-sm font-medium">Notifications</span>
              <span className="block text-2xs text-muted-foreground">Per-kind preferences</span>
            </span>
          </Button>
        </CardContent>
      </Card>

      {/* HR-managed details: name/email/role + employment record. */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle as="h3" className="flex items-center gap-2 text-sm">
            <Briefcase className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            Personal &amp; employment details
          </CardTitle>
        </CardHeader>
        <CardContent>
          <dl className="divide-y">
            <Row
              label="Sign-in email"
              value={user?.email}
              managed="hr"
              copy={user?.email ? { text: user.email, label: "sign-in email" } : undefined}
            />
            <Row label="Role" value={user?.role ? statusLabel(user.role) : null} managed="hr" />
            <Row label="Workspace" value={tenant?.name} managed="hr" />
          </dl>
          {canAccessEss && (
            <>
              <p className="mt-4 text-xs font-medium uppercase tracking-wide text-muted-foreground">Employment record</p>
              {ess.isPending ? (
                <div className="mt-2 space-y-2" role="status" aria-label="Loading employment details">
                  <Skeleton className="h-5 w-3/4" />
                  <Skeleton className="h-5 w-1/2" />
                </div>
              ) : ess.isError ? (
                <div className="mt-2">
                  <InlineErrorMessage
                    message={ess.error.message}
                    error={ess.error}
                    onRetry={() => void ess.refetch()}
                  />
                </div>
              ) : !profile ? (
                <p className="mt-2 text-sm text-muted-foreground">
                  No employee record is linked to your login yet. Ask HR to link your account.
                </p>
              ) : (
                <dl className="divide-y">
                  <Row label="Designation" value={profile.designation} managed="hr" />
                  <Row label="Department" value={profile.department} managed="hr" />
                  <Row
                    label="Joining date"
                    value={new Date(profile.joiningDate).toLocaleDateString("en-IN", {
                      day: "numeric",
                      month: "long",
                      year: "numeric",
                    })}
                    managed="hr"
                  />
                </dl>
              )}
            </>
          )}
          <div className="mt-4 flex flex-col gap-2 rounded-lg border bg-muted/40 px-3 py-3 sm:flex-row sm:items-center sm:justify-between">
            <p className="text-xs text-muted-foreground">
              These details are managed by your workspace HR team and can&apos;t be edited here. Need a
              correction?
            </p>
            {canRaiseTicket ? (
              <Button type="button" size="sm" variant="outline" onClick={requestChange} className="shrink-0">
                <LifeBuoy className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Request a change
              </Button>
            ) : (
              <span className="text-xs font-medium text-muted-foreground">Contact your HR team.</span>
            )}
          </div>
        </CardContent>
      </Card>

      {/* Documents & tax/payroll documents shortcuts (only when available). */}
      {(documentsOn || payrollOn || canAccessEss) && (
        <Card>
          <CardHeader className="pb-3">
            <CardTitle as="h3" className="flex items-center gap-2 text-sm">
              <FileText className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
              Documents &amp; tax
            </CardTitle>
          </CardHeader>
          <CardContent className="flex flex-wrap gap-2">
            {documentsOn && (
              <Button type="button" variant="outline" size="sm" onClick={() => navigate("/app/documents")}>
                My documents
              </Button>
            )}
            {payrollOn && (
              <Button type="button" variant="outline" size="sm" onClick={() => navigate("/app/payroll?tab=mine")}>
                <Wallet className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Payslips
              </Button>
            )}
            {canAccessEss && (
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() => navigate("/app/ess?section=tax-benefits")}
              >
                Tax declarations &amp; certificates
              </Button>
            )}
          </CardContent>
        </Card>
      )}
    </div>
  );
}
