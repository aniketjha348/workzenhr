"use client";

// Dashboard — KPI band in the ERP school stat-card language: each metric is
// a rounded-lg card (label, value, muted icon chip) with a hover lift when
// clickable. Two tiles carry a footer: attendance gets a 14-day sparkline,
// absence a share-of-headcount meter. No new endpoints: values come from
// OverviewDTO.
import type { ReactNode } from "react";
import {
  Briefcase,
  CalendarCheck,
  CalendarDays,
  ClipboardCheck,
  UserX,
  Users,
  type LucideIcon,
} from "lucide-react";
import { StaggerContainer, StaggerItem } from "@/components/shared/Motion";
import { navigate } from "@/components/layout/router.client";
import { formatNumber } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { MomentumSparkline } from "./MomentumSparkline";
import type { OverviewDTO } from "./DashboardShared";

const share = (part: number, whole: number) => (whole > 0 ? Math.round((part / whole) * 100) : 0);

function Tile({
  label,
  value,
  hint,
  footer,
  onClick,
  icon: Icon,
  accent = "primary",
}: {
  label: string;
  value: number | string;
  hint: string;
  footer?: ReactNode;
  onClick?: () => void;
  /** ERP school stat-card icon tint. */
  icon?: LucideIcon;
  accent?: "primary" | "success" | "danger" | "warning" | "info";
}) {
  const iconStyle: Record<NonNullable<typeof accent>, { chip: string; icon: string }> = {
    primary: { chip: "bg-primary/10", icon: "text-primary-strong" },
    success: { chip: "bg-success-subtle", icon: "text-success" },
    danger: { chip: "bg-danger-subtle", icon: "text-danger" },
    warning: { chip: "bg-warning-subtle", icon: "text-warning-foreground dark:text-warning" },
    info: { chip: "bg-info-subtle", icon: "text-info" },
  };
  const formattedValue = typeof value === "number" ? formatNumber(value) : value;
  const mutedValue = value === "—";
  const body = (
    <span
      className={cn(
        "relative flex h-full min-h-[104px] flex-col rounded-lg border border-border bg-card p-3 text-left shadow-xs sm:p-4",
        "transition-[transform,box-shadow,border-color,background-color] duration-(--motion-duration-fast) ease-(--motion-ease-standard)",
        onClick &&
          "cursor-pointer hover:-translate-y-0.5 hover:border-primary/35 hover:bg-muted/30 hover:shadow-pop",
      )}
    >
      <span className="flex items-start justify-between gap-2 sm:items-center">
        <span className="min-w-0">
          <span title={label} className="block line-clamp-2 text-compact font-medium leading-snug text-muted-foreground sm:truncate">
            {label}
          </span>
          <span className={cn("mt-1 block text-xl font-bold tabular-nums tracking-tight", mutedValue ? "text-muted-foreground" : "text-foreground")}>
            {formattedValue}
          </span>
        </span>
        {Icon && (
          <span className={cn("flex shrink-0 items-center justify-center rounded-lg p-1.5 sm:p-2", iconStyle[accent].chip)}>
            <Icon aria-hidden="true" className={cn("h-4 w-4 sm:h-5 sm:w-5", iconStyle[accent].icon)} />
          </span>
        )}
      </span>
      <span className="mt-1.5 block text-2xs leading-tight text-muted-foreground">{hint}</span>
      {footer ? <span className="mt-auto flex min-h-6 items-center pt-1.5">{footer}</span> : null}
    </span>
  );

  return onClick ? (
    <button
      type="button"
      data-no-press=""
      className="group block h-full w-full rounded-lg text-left focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
      onClick={onClick}
    >
      {body}
    </button>
  ) : (
    body
  );
}

export function DashboardKpis({
  data,
  canViewRecruitment,
  canViewLeave,
  canViewAttendance = false,
  canViewEmployees = false,
}: {
  data: OverviewDTO;
  canViewRecruitment: boolean;
  canViewLeave: boolean;
  /** attendance:read_all + attendance plan/feature enabled — unlocks the Today board. */
  canViewAttendance?: boolean;
  /** employees:read — unlocks the employee directory. */
  canViewEmployees?: boolean;
}) {
  const k = data.kpis;
  const attendanceRate = share(k.presentToday, k.totalEmployees);
  const absenceRate = share(k.absentToday, k.totalEmployees);
  const presentTrend = data.attendanceTrend.slice(-14).map((d) => d.present);

  return (
    <StaggerContainer
      staggerDelay={0.08}
      className="grid h-full grid-cols-2 gap-3 md:grid-cols-3 md:gap-4 2xl:grid-cols-6"
    >
      <StaggerItem className="h-full">
        <Tile
          accent="primary"
          icon={CalendarCheck}
          label="Present today"
          value={k.presentToday}
          hint={`${attendanceRate}% of ${formatNumber(k.totalEmployees)}`}
          onClick={canViewAttendance ? () => navigate("/app/attendance?tab=today") : undefined}
          footer={
            <span className="block w-full text-primary-strong">
              <MomentumSparkline values={presentTrend} height={24} label="Present headcount, last 14 days" />
            </span>
          }
        />
      </StaggerItem>
      <StaggerItem className="h-full">
        <Tile
          accent="info"
          icon={Users}
          label="Headcount"
          value={k.totalEmployees}
          hint="active employees"
          onClick={canViewEmployees ? () => navigate("/app/employees") : undefined}
        />
      </StaggerItem>
      <StaggerItem className="h-full">
        <Tile
          accent="warning"
          icon={CalendarDays}
          label="On leave"
          value={k.onLeaveToday}
          hint="approved today"
          onClick={
            canViewLeave
              ? () => navigate("/app/leave?tab=calendar")
              : canViewAttendance
                ? () => navigate("/app/attendance?tab=today")
                : undefined
          }
        />
      </StaggerItem>
      <StaggerItem className="h-full">
        <Tile
          accent="danger"
          icon={UserX}
          label="Absent"
          value={k.absentToday}
          hint="unmarked / no-show"
          onClick={canViewAttendance ? () => navigate("/app/attendance?tab=today") : undefined}
          footer={
            <span
              role="meter"
              aria-valuenow={absenceRate}
              aria-valuemin={0}
              aria-valuemax={100}
              aria-label={`Absence rate: ${absenceRate}%`}
              className="block h-1.5 w-full overflow-hidden rounded-full bg-muted"
            >
              <span
                className="block h-full rounded-full bg-danger/70"
                style={{ width: `${Math.min(absenceRate, 100)}%` }}
              />
            </span>
          }
        />
      </StaggerItem>
      <StaggerItem className="h-full">
        <Tile
          accent="primary"
          icon={ClipboardCheck}
          label="Approvals pending"
          value={canViewLeave ? k.pendingApprovals : "—"}
          hint={canViewLeave ? (k.pendingApprovals > 0 ? "awaiting decision" : "all caught up") : "Restricted — ask admin"}
          onClick={canViewLeave ? () => navigate("/app/inbox?tab=needs-action&module=LEAVE") : undefined}
        />
      </StaggerItem>
      <StaggerItem className="h-full">
        <Tile
          accent="info"
          icon={Briefcase}
          label="Open positions"
          value={canViewRecruitment ? k.openPositions : "—"}
          hint={canViewRecruitment ? "active requisitions" : "Restricted — ask admin"}
          onClick={canViewRecruitment ? () => navigate("/app/recruitment") : undefined}
        />
      </StaggerItem>
    </StaggerContainer>
  );
}
