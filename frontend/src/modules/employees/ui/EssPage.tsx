"use client";

// ESS "My Workspace" — personal landing page for every employee.
// Deliberately warmer/more personal than the admin dashboard.
import { useCallback } from "react";
import { useQuery } from "@tanstack/react-query";
import { Clock, FolderLock, UserRound } from "lucide-react";
import { EmptyState } from "@/components/shared/EmptyState";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { useTenantSession, usePermissions } from "@/modules/auth/services/session-store.client";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { cn } from "@/shared/utils/cn";
import type { AnnouncementDTO } from "@/modules/communications/types";
import type { AttendanceRecordDTO, HolidayDTO } from "@/modules/attendance/types";
import type { LeaveBalanceDTO, LeaveRequestDTO } from "@/modules/leave/types";
import type { PayslipDTO } from "@/modules/payroll/types";
import { CardSkeleton, Chip, EssGreeting, QuickLink } from "./ess/EssBits";
import { CheckInCard } from "./ess/EssCheckInCard";
import { BalancesCard } from "./ess/EssBalancesCard";
import { MyRequestsCard } from "./ess/EssMyRequestsCard";
import { PayslipsCard } from "./ess/EssPayslipsCard";
import { TaxCertificatesCard } from "./ess/EssTaxCertificatesCard";
import { TaxDeclarationsCard } from "./ess/EssTaxDeclarationsCard";
import { FbpCard } from "./ess/EssFbpCard";
import { AnnouncementsCard } from "./ess/EssAnnouncementsCard";
import { HolidaysCard } from "./ess/EssHolidaysCard";
import { MfaCard } from "@/modules/auth/ui/MfaCard";
import { useI18n } from "@/shared/i18n";

interface EssDTO {
  todayAttendance: AttendanceRecordDTO | null;
  balances: LeaveBalanceDTO[];
  myRequests: LeaveRequestDTO[];
  payslips: PayslipDTO[];
  announcements: AnnouncementDTO[];
  holidays: HolidayDTO[];
  profile: {
    employeeId: string;
    name: string;
    employeeCode: string;
    designation: string | null;
    department: string | null;
    joiningDate: string;
  } | null;
}

type EssTab = "overview" | "tax-benefits" | "security";

export default function EssPage() {
  const session = useTenantSession();
  const { t, formatDate } = useI18n();
  const essTabs: { key: EssTab; label: string }[] = [
    { key: "overview", label: t("ess.tabs.overview") },
    { key: "tax-benefits", label: t("ess.tabs.taxBenefits") },
    { key: "security", label: t("ess.tabs.security") },
  ];
  const permissions = usePermissions();
  const features = session?.tenant.features ?? {};
  const attendanceOn = features.attendance !== false;
  const leaveOn = features.leave !== false;

  const [sectionParam, setSectionParam] = useUrlString("section", "overview");
  const section: EssTab = essTabs.some((tab) => tab.key === sectionParam) ? (sectionParam as EssTab) : "overview";

  const canAccessEss = hasPerm(permissions, "ess:access");
  const ess = useQuery({
    queryKey: ["tenant", "ess"],
    queryFn: () => api.get<EssDTO>("/api/v1/tenant/ess"),
    enabled: canAccessEss,
  });
  const refetchEss = ess.refetch;
  const handleRetry = useCallback(() => {
    void refetchEss();
  }, [refetchEss]);

  const profile = ess.data?.profile ?? null;
  const firstName = (profile?.name ?? session?.user.name ?? "there").split(" ")[0];
  const hour = new Date().getHours();
  const greeting = hour < 12 ? t("ess.greeting.morning") : hour < 17 ? t("ess.greeting.afternoon") : t("ess.greeting.evening");
  const todayLabel = formatDate(new Date(), {
    weekday: "long", day: "numeric", month: "long", year: "numeric",
  });

  if (!canAccessEss) {
    return (
      <>
        <PageHeader title={t("ess.title")} description="Employee self-service portal." />
        <RestrictedState what="use employee self-service" />
      </>
    );
  }

  if (ess.isError) {
    const noProfile = ess.error instanceof ApiClientError && ess.error.code === "NO_EMPLOYEE_PROFILE";
    return (
      <>
        <EssGreeting greeting={greeting} firstName={firstName} todayLabel={todayLabel} />
        {noProfile ? (
          <EmptyState
            title="No employee profile linked"
            description="Your login is not attached to an employee record yet. Ask HR to link your account before using self-service."
          />
        ) : (
          <InlineErrorMessage message={ess.error.message} error={ess.error} onRetry={handleRetry} />
        )}
      </>
    );
  }

  const data = ess.data;
  const bothRow1 = attendanceOn && leaveOn;

  return (
    <>
      <EssGreeting greeting={greeting} firstName={firstName} todayLabel={todayLabel}>
        {profile && (
          <div className="flex flex-wrap gap-1.5">
            {profile.designation && <Chip>{profile.designation}</Chip>}
            {profile.department && <Chip>{profile.department}</Chip>}
            <Chip mono>{profile.employeeCode}</Chip>
          </div>
        )}
      </EssGreeting>

      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2">
          {hasPerm(permissions, "employees:read") && profile && (
            <QuickLink icon={UserRound} label="My profile" onClick={() => navigate(`/app/employees/${profile.employeeId}`)} />
          )}
          <QuickLink icon={FolderLock} label="Documents" onClick={() => navigate("/app/documents")} />
          {attendanceOn && <QuickLink icon={Clock} label="Attendance" onClick={() => navigate("/app/attendance")} />}
        </div>
      </div>

      <SegmentedTabs tabs={essTabs} active={section} onChange={(k) => setSectionParam(k)} />

      {section === "overview" && (
        <div className="space-y-5">
          {(attendanceOn || leaveOn) && (
            <div className={cn("grid gap-4", bothRow1 ? "md:grid-cols-2 lg:grid-cols-5" : "grid-cols-1")}>
              {attendanceOn && (
                <div className={cn(bothRow1 && "lg:col-span-3")}>
                  {data ? <CheckInCard record={data.todayAttendance} /> : <CardSkeleton />}
                </div>
              )}
              {leaveOn && (
                <div className={cn(bothRow1 && "lg:col-span-2")}>
                  {data ? <BalancesCard balances={data.balances} /> : <CardSkeleton />}
                </div>
              )}
            </div>
          )}

          <div className={cn("grid gap-4", leaveOn ? "md:grid-cols-2" : "grid-cols-1")}>
            {leaveOn && (data ? <MyRequestsCard requests={data.myRequests} balances={data.balances} /> : <CardSkeleton />)}
            {data ? <PayslipsCard payslips={data.payslips} /> : <CardSkeleton />}
          </div>

          <div className="grid gap-4 md:grid-cols-2">
            {data ? <AnnouncementsCard announcements={data.announcements} /> : <CardSkeleton />}
            {data ? <HolidaysCard holidays={data.holidays} /> : <CardSkeleton />}
          </div>
        </div>
      )}

      {section === "tax-benefits" && (
        <div className="max-w-4xl space-y-5">
          <TaxCertificatesCard enabled={canAccessEss} />
          <TaxDeclarationsCard employeeId={profile?.employeeId ?? null} enabled={canAccessEss} />
          <FbpCard employeeId={profile?.employeeId ?? null} employeeIdKnown={!!ess.data} />
        </div>
      )}

      {section === "security" && (
        <div className="max-w-3xl">
          <MfaCard />
        </div>
      )}
    </>
  );
}
