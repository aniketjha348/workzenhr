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
  const iconColor: Record<NonNullable<typeof accent>, string> = {
    primary: "text-primary",
    success: "text-success",
    danger: "text-danger",
    warning: "text-warning",
    info: "text-info",
  };
  const formattedValue = typeof value === "number" ? formatNumber(value) : value;
  const body = (
    <span
      className={cn(
        "relative flex h-full min-h-[112px] flex-col rounded-lg border border-border bg-card p-4 text-left shadow-xs",
        "transition-[transform,box-shadow,border-color,background-color] duration-(--motion-duration-fast) ease-(--motion-ease-standard)",
        onClick &&
          "cursor-pointer hover:-translate-y-0.5 hover:border-primary/35 hover:bg-muted/30 hover:shadow-pop",
      )}
    >
      <span className="flex items-center justify-between gap-2.5">
        <span className="min-w-0">
          <span title={label} className="block text-[13px] font-medium text-muted-foreground">
            {label}
          </span>
          <span className="mt-1 block text-xl font-bold tabular-nums tracking-tight text-foreground">
            {formattedValue}
          </span>
        </span>
        {Icon && (
          <span className="flex shrink-0 items-center justify-center rounded-lg bg-primary/10 p-2">
            <Icon aria-hidden="true" className={cn("h-5 w-5", iconColor[accent])} />
          </span>
        )}
      </span>
      <span className="mt-1.5 block text-[11px] leading-tight text-muted-foreground">{hint}</span>
      <span className="mt-auto flex h-5 items-center pt-1.5">{footer ?? null}</span>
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
      className="grid h-full grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3 2xl:grid-cols-6"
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
            <span className="block w-full text-primary">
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
          hint={canViewLeave ? (k.pendingApprovals > 0 ? "awaiting decision" : "all caught up") : "requires leave:read_all"}
          onClick={canViewLeave ? () => navigate("/app/inbox?tab=needs-action&module=LEAVE") : undefined}
        />
      </StaggerItem>
      <StaggerItem className="h-full">
        <Tile
          accent="info"
          icon={Briefcase}
          label="Open positions"
          value={canViewRecruitment ? k.openPositions : "—"}
          hint={canViewRecruitment ? "active requisitions" : "requires recruitment:read"}
          onClick={canViewRecruitment ? () => navigate("/app/recruitment") : undefined}
        />
      </StaggerItem>
    </StaggerContainer>
  );
}
