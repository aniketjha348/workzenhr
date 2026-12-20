"use client";

// Dashboard — KPI band. erp-ui-kit MetricCard-style floating tiles:
// each metric is its own rounded card with a tinted top accent bar and a
// hover lift when clickable (no icons in stat cards, labels never wrap,
// grid uses CONTAINER queries so the band adapts to its slot). Two tiles
// carry a footer: attendance gets a 14-day sparkline, absence a
// share-of-headcount meter. No new endpoints: values come from OverviewDTO.
import type { ReactNode } from "react";
import {
  ArrowUpRight,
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
import { MomentumSparkline } from "./MomentumSparkline";
import type { OverviewDTO } from "./DashboardShared";

const share = (part: number, whole: number) => (whole > 0 ? Math.round((part / whole) * 100) : 0);

function Tile({
  label,
  value,
  hint,
  footer,
  onClick,
  emphasis,
  icon: Icon,
  accent = "primary",
}: {
  label: string;
  value: number | string;
  hint: string;
  footer?: ReactNode;
  onClick?: () => void;
  emphasis?: boolean;
  /** ERP MetricCard-style tinted icon chip. */
  icon?: LucideIcon;
  accent?: "primary" | "success" | "danger" | "warning" | "info";
}) {
  const barColor: Record<NonNullable<typeof accent>, string> = {
    primary: "bg-primary/70",
    success: "bg-success/70",
    danger: "bg-danger/70",
    warning: "bg-warning/70",
    info: "bg-info/70",
  };
  const tintClass: Record<NonNullable<typeof accent>, string> = {
    primary: "bg-primary/[0.04]",
    success: "bg-success/[0.04]",
    danger: "bg-danger/[0.04]",
    warning: "bg-warning/[0.04]",
    info: "bg-info/[0.04]",
  };
  const chipClass: Record<NonNullable<typeof accent>, string> = {
    primary: "bg-primary/10 text-primary",
    success: "bg-success-subtle text-success",
    danger: "bg-danger-subtle text-danger",
    warning: "bg-warning-subtle text-warning-foreground dark:text-warning",
    info: "bg-info-subtle text-info",
  };
  const formattedValue = typeof value === "number" ? formatNumber(value) : value;
  const body = (
    <span
      className={
        "relative flex h-full min-h-[120px] flex-col gap-1 overflow-hidden rounded-lg border bg-card p-4 text-left shadow-card " +
        "transition-[transform,box-shadow,border-color,background-color] duration-(--motion-duration-fast) ease-(--motion-ease-standard) " +
        (emphasis ? `${tintClass[accent]} ` : "") +
        (onClick
          ? "cursor-pointer hover:-translate-y-0.5 hover:border-primary/35 hover:shadow-pop hover:bg-muted/40 group-hover:border-border "
          : "")
      }
    >
      <span aria-hidden="true" className={`absolute inset-x-0 top-0 h-1 ${barColor[accent]}`} />
      <span className="flex items-center justify-between gap-1.5">
        <span title={label} className="truncate text-2xs font-semibold uppercase tracking-[0.06em] text-muted-foreground">
          {label}
        </span>
        <span className="flex shrink-0 items-center gap-1">
          {Icon && (
            <span className={`flex h-7 w-7 items-center justify-center rounded-lg ${chipClass[accent]}`}>
              <Icon aria-hidden="true" className="h-3.5 w-3.5" />
            </span>
          )}
          {onClick && (
            <ArrowUpRight
              aria-hidden="true"
              className="h-3.5 w-3.5 shrink-0 text-muted-foreground/40 transition-all duration-(--motion-duration-fast) group-hover:-translate-y-0.5 group-hover:translate-x-0.5 group-hover:text-foreground"
            />
          )}
        </span>
      </span>
      <span className="font-display text-2xl font-semibold leading-8 tracking-tight tabular-nums text-foreground">{formattedValue}</span>
      <span className="mt-auto truncate text-2xs text-muted-foreground">{hint}</span>
      <span className="mt-1 flex h-6 items-center">{footer ?? null}</span>
    </span>
  );

  return onClick ? (
    <button
      type="button"
      data-no-press=""
      className="group block h-full w-full rounded-lg focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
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
    <div className="@container">
      <StaggerContainer className="grid grid-cols-2 gap-3 @lg:grid-cols-3 @3xl:grid-cols-6">
        <StaggerItem className="h-full">
        <Tile
          emphasis
          accent="success"
          icon={CalendarCheck}
          label="Present today"
          value={k.presentToday}
          hint={`${attendanceRate}% of ${formatNumber(k.totalEmployees)}`}
          onClick={canViewAttendance ? () => navigate("/app/attendance?tab=today") : undefined}
          footer={
            <span className="block w-full text-success">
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
              <span className="block h-full rounded-full bg-danger/70" style={{ width: `${Math.min(absenceRate, 100)}%` }} />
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
    </div>
  );
}
