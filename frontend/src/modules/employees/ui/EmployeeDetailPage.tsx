"use client";

// Employee detail — profile, job & salary, documents and history timeline.
import { useCallback, useState } from "react";
import { CalendarDays, FileText, History, MapPin, Network, Users, Wallet } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { CopyButton } from "@/components/shared/CopyButton";
import { MetricCard } from "@/components/shared/MetricCard";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { EmployeeFormDialog } from "@/modules/employees/ui/EmployeeFormDialog";
import { EmployeeStatusDialog, type StatusAction } from "@/modules/employees/ui/EmployeeStatusDialog";
import { ResetPasswordDialog } from "@/modules/employees/ui/ResetPasswordDialog";
import { MetaChip, StatusMenu } from "./EmployeeDetailBits";
import { EmployeeLifecycleStrip } from "./EmployeeLifecycleStrip";
import { DocumentsTab, HistoryTab, ProfileTab } from "./EmployeeDetailTabs";
import { JobTab } from "./EmployeeDetailJobTab";
import {
  Assets360Tab,
  Attendance360Tab,
  Expenses360Tab,
  Leave360Tab,
  Payslips360Tab,
} from "./EmployeeDetail360Tabs";
import { RehireDialog } from "./RehireDialog";
import { SalaryRevisionDialog } from "./SalaryRevisionDialog";
import { UploadDocumentDialog } from "./UploadDocumentDialog";
import { ApiClientError } from "@/shared/middleware/client-api.client";
import { useEmployeeDetail } from "@/modules/employees/services/employee-queries";
import { fmtDate } from "@/shared/utils/format";
import { navigate } from "@/components/layout/router.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";

/** Human-readable tenure from a joining date, e.g. "2y 4m" / "3m". */
function tenureLabel(joiningDate: string | null | undefined): string {
  if (!joiningDate) return "—";
  const join = new Date(joiningDate);
  if (Number.isNaN(join.getTime())) return "—";
  const now = new Date();
  let months = (now.getFullYear() - join.getFullYear()) * 12 + (now.getMonth() - join.getMonth());
  if (now.getDate() < join.getDate()) months -= 1;
  if (months < 0) return "—";
  const years = Math.floor(months / 12);
  const rest = months % 12;
  if (years <= 0) return `${rest}m`;
  return rest > 0 ? `${years}y ${rest}m` : `${years}y`;
}

export default function EmployeeDetailPage({ employeeId }: { employeeId: string }) {
  const permissions = usePermissions();
  const session = useTenantSession();
  const canRead = hasPerm(permissions, "employees:read");
  // Employee 360° tabs: each mirrors the permission + plan/feature gate of
  // its own module page so a tab never links into a RestrictedState.
  const planModules = session?.planModules ?? [];
  const features = session?.tenant.features;
  const canView360Attendance =
    hasPerm(permissions, "attendance:read_all") &&
    features?.attendance !== false &&
    planModules.includes("attendance");
  const canView360Leave =
    hasPerm(permissions, "leave:read_all") &&
    features?.leave !== false &&
    planModules.includes("leave");
  const canView360Payslips =
    hasPerm(permissions, "payroll:read_all") &&
    features?.payroll !== false &&
    planModules.includes("payroll");
  const canView360Expenses = hasPerm(permissions, "expenses:read_all");
  const canView360Assets = hasPerm(permissions, "assets:read");
  const canWrite = hasPerm(permissions, "employees:write");
  const canReadSalary = hasPerm(permissions, "employees:read_salary");
  const canUploadDocs = hasPerm(permissions, "documents:write");
  const canProcessPayroll = hasPerm(permissions, "payroll:process");

  const [editOpen, setEditOpen] = useState(false);
  const [resetOpen, setResetOpen] = useState(false);
  const [statusAction, setStatusAction] = useState<StatusAction | null>(null);
  const [uploadOpen, setUploadOpen] = useState(false);
  const [revisionOpen, setRevisionOpen] = useState(false);
  const [rehireOpen, setRehireOpen] = useState(false);

  // URL Batch 4: ?tab= (profile stripped). Garbage narrows to "profile"
  // WITHOUT write-back. No tab is perm-gated in the TabsList (the salary
  // gate lives inside the job pane), so no perm fallback applies here.
  const [tabParam, setTabParam] = useUrlString("tab", "profile");
  const detailTab =
    tabParam === "profile" ||
    tabParam === "job" ||
    tabParam === "documents" ||
    tabParam === "history" ||
    (tabParam === "attendance" && canView360Attendance) ||
    (tabParam === "leave" && canView360Leave) ||
    (tabParam === "payslips" && canView360Payslips) ||
    (tabParam === "expenses" && canView360Expenses) ||
    (tabParam === "assets" && canView360Assets)
      ? tabParam
      : "profile";

  const query = useEmployeeDetail(employeeId, { enabled: canRead });
  const refetchQuery = query.refetch;
  const handleRetry = useCallback(() => {
    void refetchQuery();
  }, [refetchQuery]);

  if (!canRead) {
    return (
      <>
        <PageHeader icon={Users} animate title="Employee" backTo="/app/employees" />
        <RestrictedState what="view employee profiles" />
      </>
    );
  }

  if (query.isError) {
    const notFound = query.error instanceof ApiClientError && query.error.status === 404;
    return (
      <>
        <PageHeader title="Employee" backTo="/app/employees" />
        {notFound ? (
          <EmptyState
            title="Employee not found"
            description="This employee does not exist in your workspace, or belongs to a different organization."
            action={<Button variant="outline" onClick={() => navigate("/app/employees")}>Back to directory</Button>}
          />
        ) : (
          <InlineErrorMessage message={query.error.message} error={query.error} onRetry={handleRetry} />
        )}
      </>
    );
  }

  if (query.isLoading || !query.data) {
    return (
      <>
        <PageHeader title="Employee" backTo="/app/employees" />
        <Card className="shadow-xs">
          <CardContent className="space-y-3 p-6">
            <Skeleton className="h-6 w-56" />
            <Skeleton className="h-4 w-full max-w-80" />
          </CardContent>
        </Card>
      </>
    );
  }

  const { employee, department, designation, manager, salaryStructures, events, documents } = query.data;
  const name = employee.name ?? `${employee.firstName} ${employee.lastName}`;

  return (
    <>
      <PageHeader
        icon={Users}
        title={name}
        description={`Employee profile · ${employee.employeeCode}`}
        breadcrumbs={[
          { label: "People" },
          { label: "Employees", to: "/app/employees" },
          { label: name },
        ]}
        actions={
          <>
            {canWrite && (
              <>
                {employee.employmentStatus === "EXITED" && (
                  <Button variant="outline" onClick={() => setRehireOpen(true)}>Rehire</Button>
                )}
                {employee.hasLogin && (
                  <Button variant="outline" onClick={() => setResetOpen(true)}>Reset password</Button>
                )}
                <StatusMenu
                  employmentStatus={employee.employmentStatus}
                  onAction={setStatusAction}
                />
                <Button onClick={() => setEditOpen(true)}>Edit</Button>
              </>
            )}
          </>
        }
      />

      <Card className="mt-4">
        <CardContent className="flex flex-col gap-4 p-5 sm:flex-row sm:items-start">
          <UserAvatar name={name} className="h-14 w-14 text-lg" />
          <div className="min-w-0 flex-1 space-y-2">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-lg font-semibold">{name}</h2>
              <span className="inline-flex items-center gap-1">
                <Badge variant="outline" className="font-mono text-xs tracking-wide">{employee.employeeCode}</Badge>
                <CopyButton text={employee.employeeCode} label="employee code" />
              </span>
              <StatusBadge value={employee.employmentStatus} />
            </div>
            <div className="flex flex-wrap items-center gap-1.5">
              {employee.designationTitle && <MetaChip>{employee.designationTitle}</MetaChip>}
              {employee.departmentName && <MetaChip>{employee.departmentName}</MetaChip>}
              {employee.workLocation && (
                <MetaChip><MapPin className="mr-1 h-3 w-3" />{employee.workLocation}</MetaChip>
              )}
              <button
                type="button"
                onClick={() => navigate(`/app/organization?tab=chart&employee=${employee.id}`)}
                className="inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-xs text-muted-foreground hover:bg-muted hover:text-foreground focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring"
              >
                <Network className="h-3 w-3" aria-hidden="true" />
                View in org chart
              </button>
            </div>
            <p className="text-sm text-muted-foreground">
              {manager ? (
                <>
                  Reports to{" "}
                  <button type="button" onClick={() => navigate(`/app/employees/${employee.managerId}`)} className="font-medium text-foreground hover:text-primary-strong hover:underline">
                    {manager.name}
                  </button>{" "}
                  ·{" "}
                </>
              ) : "No reporting manager · "}
              Joined {fmtDate(employee.joiningDate)}
            </p>
            <EmployeeLifecycleStrip employee={employee} />
          </div>
        </CardContent>
      </Card>

      {/* ERP MetricCard band: quick facts at a glance. */}
      <div className="mt-4 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Tenure"
          value={tenureLabel(employee.joiningDate)}
          icon={CalendarDays}
          iconColor="text-primary-strong"
          iconBgColor="bg-primary/10"
          description={`Joined ${fmtDate(employee.joiningDate)}`}
        />
        <MetricCard
          label="Documents"
          value={documents.length}
          icon={FileText}
          iconColor="text-info"
          iconBgColor="bg-info-subtle"
          description="On file"
        />
        <MetricCard
          label="History events"
          value={events.length}
          icon={History}
          iconColor="text-warning-foreground dark:text-warning"
          iconBgColor="bg-warning-subtle"
          description="Recorded changes"
        />
        {canReadSalary && (
          <MetricCard
            label="Salary structures"
            value={salaryStructures.length}
            icon={Wallet}
            iconColor="text-success"
            iconBgColor="bg-success-subtle"
            description="Assigned structures"
          />
        )}
      </div>

      <Tabs value={detailTab} onValueChange={(v) => setTabParam(v)} className="mt-4">
        <TabsList aria-label="Employee sections" className="max-w-full justify-start overflow-x-auto">
          <TabsTrigger value="profile">Profile</TabsTrigger>
          <TabsTrigger value="job">Job &amp; salary</TabsTrigger>
          {canView360Attendance && <TabsTrigger value="attendance">Attendance</TabsTrigger>}
          {canView360Leave && <TabsTrigger value="leave">Leave</TabsTrigger>}
          {canView360Payslips && <TabsTrigger value="payslips">Payslips</TabsTrigger>}
          {canView360Expenses && <TabsTrigger value="expenses">Expenses</TabsTrigger>}
          {canView360Assets && <TabsTrigger value="assets">Assets</TabsTrigger>}
          <TabsTrigger value="documents">Documents ({documents.length})</TabsTrigger>
          <TabsTrigger value="history">History</TabsTrigger>
        </TabsList>

        <ProfileTab employee={employee} canWrite={canWrite} onEditPersonal={() => setEditOpen(true)} />
        <JobTab
          employee={employee}
          department={department}
          designation={designation}
          manager={manager}
          salaryStructures={salaryStructures}
          canReadSalary={canReadSalary}
          canProcessPayroll={canProcessPayroll}
          onNewRevision={() => setRevisionOpen(true)}
        />
        <DocumentsTab documents={documents} canUploadDocs={canUploadDocs} onUploadDocument={() => setUploadOpen(true)} />
        <HistoryTab events={events} employeeId={employee.id} />
        {canView360Attendance && <Attendance360Tab employeeId={employee.id} />}
        {canView360Leave && <Leave360Tab employeeId={employee.id} />}
        {canView360Payslips && <Payslips360Tab employeeId={employee.id} />}
        {canView360Expenses && <Expenses360Tab employeeId={employee.id} />}
        {canView360Assets && <Assets360Tab employeeId={employee.id} />}
      </Tabs>

      <EmployeeFormDialog open={editOpen} onOpenChange={setEditOpen} employee={employee} />

      <ResetPasswordDialog employee={{ id: employee.id, name }} open={resetOpen} onOpenChange={setResetOpen} />

      <EmployeeStatusDialog
        employee={employee}
        action={statusAction}
        open={Boolean(statusAction)}
        onOpenChange={(o) => { if (!o) setStatusAction(null); }}
      />

      <UploadDocumentDialog
        open={uploadOpen}
        onOpenChange={setUploadOpen}
        employeeId={employee.id}
      />

      <SalaryRevisionDialog
        open={revisionOpen}
        onOpenChange={setRevisionOpen}
        employeeId={employee.id}
        current={salaryStructures[0] ?? null}
      />

      <RehireDialog
        employee={employee}
        open={rehireOpen}
        onOpenChange={setRehireOpen}
      />
    </>
  );
}
