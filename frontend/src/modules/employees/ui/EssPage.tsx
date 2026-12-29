"use client";

// ESS "My Workspace" — mobile-first employee command centre (#61).
//
// Layout (mobile first): greeting header with workspace context + inbox
// badge + account avatar, primary workday card (today's shift + punch),
// permission/feature/plan-aware quick actions, leave summary, payslips,
// announcements/holidays, and manager-only widgets (team attendance snapshot
// + approvals waiting on me) that never render for plain employees.

import { useCallback, useId, useMemo } from "react";
import { UserCircle } from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { EmptyState } from "@/components/shared/EmptyState";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { ApiClientError } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { useTenantSession, usePermissions } from "@/modules/auth/services/session-store.client";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { cn } from "@/shared/utils/cn";
import { useEssSummary } from "@/modules/employees/services/employee-ess-queries";
import { essQuickActionsFor } from "@/modules/employees/services/ess-quick-actions";
import { canApproveAny } from "@/modules/approvals/services/approval-queries";
import { NotificationBadgeLink } from "@/modules/notifications/ui/NotificationBadgeLink";
import { CardSkeleton, Chip, EssGreeting } from "./ess/EssBits";
import { CheckInCard } from "./ess/EssCheckInCard";
import { BalancesCard } from "./ess/EssBalancesCard";
import { MyRequestsCard } from "./ess/EssMyRequestsCard";
import { PayslipsCard } from "./ess/EssPayslipsCard";
import { TaxCertificatesCard } from "./ess/EssTaxCertificatesCard";
import { TaxDeclarationsCard } from "./ess/EssTaxDeclarationsCard";
import { EssProfileChangeCard } from "./ess/EssProfileChangeCard";
import { EssDocumentsCard } from "./ess/EssDocumentsCard";
import { FbpCard } from "./ess/EssFbpCard";
import { AnnouncementsCard } from "./ess/EssAnnouncementsCard";
import { HolidaysCard } from "./ess/EssHolidaysCard";
import { ApprovalsSnapshotCard, TeamAttendanceCard, TeamPulseSection } from "./ess/EssManagerCards";
import { MfaCard } from "@/modules/auth/ui/MfaCard";
import { useI18n } from "@/shared/i18n";

type EssTab = "overview" | "tax-benefits" | "security";

const EMPTY_FEATURES: Record<string, boolean> = {};
const EMPTY_MODULES: string[] = [];

export default function EssPage() {
  const tabsId = useId();
  const session = useTenantSession();
  const { t, formatDate } = useI18n();
  const essTabs: { key: EssTab; label: string }[] = [
    { key: "overview", label: t("ess.tabs.overview") },
    { key: "tax-benefits", label: t("ess.tabs.taxBenefits") },
    { key: "security", label: t("ess.tabs.security") },
  ];
  const permissions = usePermissions();
  const features = session?.tenant.features ?? EMPTY_FEATURES;
  const planModules = session?.planModules ?? EMPTY_MODULES;
  const attendanceOn = features.attendance !== false && planModules.includes("attendance");
  const leaveOn = features.leave !== false && planModules.includes("leave");

  const [sectionParam, setSectionParam] = useUrlString("section", "overview");
  const section: EssTab = essTabs.some((tab) => tab.key === sectionParam) ? (sectionParam as EssTab) : "overview";

  const canAccessEss = hasPerm(permissions, "ess:access");
  const ess = useEssSummary({ enabled: canAccessEss });
  const refetchEss = ess.refetch;
  const handleRetry = useCallback(() => {
    void refetchEss();
  }, [refetchEss]);

  const quickActions = useMemo(
    () => essQuickActionsFor(permissions, features, planModules),
    [permissions, features, planModules]
  );
  const showTeamAttendance = attendanceOn && hasPerm(permissions, "attendance:read_all");
  const showApprovalsWidget = canApproveAny(permissions);
  const hasManagerWidgets = showTeamAttendance || showApprovalsWidget;

  const profile = ess.data?.profile ?? null;
  const displayName = profile?.name ?? session?.user.name ?? "there";
  const firstName = displayName.split(" ")[0];
  const hour = new Date().getHours();
  const greeting = hour < 12 ? t("ess.greeting.morning") : hour < 17 ? t("ess.greeting.afternoon") : t("ess.greeting.evening");
  const todayLabel = formatDate(new Date(), {
    weekday: "long", day: "numeric", month: "long", year: "numeric",
  });

  // Header controls shared by every state: inbox badge + account avatar.
  const headerActions = (
    <>
      <NotificationBadgeLink />
      <Link
        to="/app/account"
        aria-label="My account"
        className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full outline-none focus-visible:ring-2 focus-visible:ring-ring max-sm:h-11 max-sm:w-11"
      >
        <UserAvatar name={displayName} className="h-8 w-8" />
      </Link>
    </>
  );

  if (!canAccessEss) {
    return (
      <>
        <PageHeader icon={UserCircle} animate title={t("ess.title")} description="Employee self-service portal." />
        <RestrictedState what="use employee self-service" />
      </>
    );
  }

  if (ess.isError) {
    const noProfile = ess.error instanceof ApiClientError && ess.error.code === "NO_EMPLOYEE_PROFILE";
    return (
      <>
        <EssGreeting greeting={greeting} firstName={firstName} todayLabel={todayLabel} actions={headerActions} />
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

  return (
    <>
      <EssGreeting greeting={greeting} firstName={firstName} todayLabel={todayLabel} actions={headerActions}>
        <div className="flex flex-wrap items-center gap-1.5">
          {session?.tenant.name && <Chip>{session.tenant.name}</Chip>}
          {profile?.designation && <Chip>{profile.designation}</Chip>}
          {profile?.department && <Chip>{profile.department}</Chip>}
          {profile?.employeeCode && <Chip mono>{profile.employeeCode}</Chip>}
        </div>
      </EssGreeting>

      <SegmentedTabs
        tabs={essTabs}
        active={section}
        onChange={(k) => setSectionParam(k)}
        idPrefix={tabsId}
        panelMode="active"
        aria-label="Employee self-service sections"
      />

      <SegmentedTabPanel idPrefix={tabsId} tabKey={section} activeKey={section} className="mt-4">
      {section === "overview" && (
        <div className="space-y-4">
          {/* 1. Primary workday card: today's shift + punch state/action. */}
          {attendanceOn && (
            <div>{data ? <CheckInCard record={data.todayAttendance} /> : <CardSkeleton />}</div>
          )}

          {/* 2. Quick actions grid — permission, feature and plan-module aware. */}
          {quickActions.length > 0 && (
            <section aria-labelledby="ess-quick-actions-title">
              <h2 id="ess-quick-actions-title" className="mb-2 text-sm font-semibold">Quick actions</h2>
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
                {quickActions.map((action) => (
                  <Link
                    key={action.id}
                    to={action.to}
                    className="flex min-h-24 flex-col items-start justify-between gap-3 rounded-lg border bg-card p-3.5 text-left shadow-xs outline-none transition-[background-color,box-shadow,transform] hover:-translate-y-0.5 hover:bg-accent/60 hover:shadow-xs focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transform-none"
                  >
                    <span className="rounded-md bg-primary/10 p-1.5 text-primary-strong">
                      <action.icon className="h-4 w-4" aria-hidden="true" />
                    </span>
                    <span className="text-sm font-medium leading-tight">{action.label}</span>
                  </Link>
                ))}
              </div>
            </section>
          )}

          {/* 3. Leave balances + payslips; my requests below lists the next pending request. */}
          <div className={cn("grid gap-4", leaveOn ? "md:grid-cols-2" : "grid-cols-1")}>
            {leaveOn && (
              <div>{data ? <BalancesCard balances={data.balances} canApply={hasPerm(permissions, "leave:request")} /> : <CardSkeleton />}</div>
            )}
            {data ? <PayslipsCard payslips={data.payslips} /> : <CardSkeleton />}
          </div>
          {leaveOn && (
            <div>{data ? <MyRequestsCard requests={data.myRequests} balances={data.balances} canApply={hasPerm(permissions, "leave:request")} /> : <CardSkeleton />}</div>
          )}

          {/* 3b. Self-maintained profile details: edits become HR approval requests. */}
          <EssProfileChangeCard profile={profile} enabled={canAccessEss} />

          {/* 3c. Document vault summary (#116): signatures waiting + latest files. */}
          <EssDocumentsCard />

          {/* 4. Manager-only widgets: never shown to employees without the permission. */}
          {hasManagerWidgets && (
            <section aria-labelledby="ess-manager-title" className="space-y-2">
              <h2 id="ess-manager-title" className="text-sm font-semibold">For managers</h2>
              <div className={cn("grid gap-4", showTeamAttendance && showApprovalsWidget && "md:grid-cols-2")}>
                {showTeamAttendance && <TeamAttendanceCard />}
                {showApprovalsWidget && <ApprovalsSnapshotCard />}
              </div>
            </section>
          )}

          {/* 4b. MSS team pulse (#111): roster + attendance + on-leave + pending.
              Self-hides when the caller has no direct reports. */}
          <TeamPulseSection enabled={Boolean(data?.profile?.employeeId)} />

          {/* 5. Upcoming holidays and announcements, lowest priority. */}
          <div className="grid gap-4 md:grid-cols-2">
            {data ? <AnnouncementsCard announcements={data.announcements} /> : <CardSkeleton />}
            {data ? <HolidaysCard holidays={data.holidays} /> : <CardSkeleton />}
          </div>
        </div>
      )}

      {section === "tax-benefits" && (
        <div className="max-w-4xl space-y-4">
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
      </SegmentedTabPanel>
    </>
  );
}
