"use client";

// Dashboard — KPI band. One bordered metric strip (Zoho People-style):
// uniform tiles separated by hairline dividers instead of six floating cards.
// Per the dashboards guideline: no icons in stat cards, labels never wrap
// (truncate), and the responsive grid uses CONTAINER queries so the band
// adapts to its slot, not the viewport. Two tiles carry a footer: attendance
// gets a 14-day sparkline, absence a share-of-headcount meter. No new
// endpoints — every value comes from OverviewDTO.
import type { ReactNode } from "react";
import { ArrowUpRight } from "lucide-react";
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
  accent = "primary",
}: {
  label: string;
  value: number | string;
  hint: string;
  footer?: ReactNode;
  onClick?: () => void;
  emphasis?: boolean;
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
  const formattedValue = typeof value === "number" ? formatNumber(value) : value;
  const body = (
    <span
      className={
        "relative flex h-full min-h-[120px] flex-col gap-1 bg-card p-4 text-left transition-colors duration-(--motion-duration-fast) " +
        (emphasis ? `${tintClass[accent]} ` : "") +
        (onClick ? "group-hover:bg-muted/45 " : "")
      }
    >
      <span aria-hidden="true" className={`absolute inset-x-0 top-0 h-0.5 ${barColor[accent]}`} />
      <span className="flex items-center justify-between gap-1.5">
        <span title={label} className="truncate text-2xs font-semibold uppercase tracking-[0.06em] text-muted-foreground">
          {label}
        </span>
        {onClick && (
          <ArrowUpRight
            aria-hidden="true"
            className="h-3.5 w-3.5 shrink-0 text-muted-foreground/40 transition-all duration-(--motion-duration-fast) group-hover:-translate-y-0.5 group-hover:translate-x-0.5 group-hover:text-foreground"
          />
        )}
      </span>
      <span className="font-display text-2xl font-semibold leading-8 tracking-tight tabular-nums text-foreground">{formattedValue}</span>
      <span className="mt-auto truncate text-2xs text-muted-foreground">{hint}</span>
      <span className="mt-1 flex h-6 items-center">{footer ?? null}</span>
    </span>
  );

  return onClick ? (
    <button
      type="button"
      className="group block h-full w-full bg-card focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring"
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
      <div className="grid grid-cols-2 gap-px overflow-hidden rounded-lg border bg-border shadow-card @lg:grid-cols-3 @3xl:grid-cols-6">
        <Tile
          emphasis
          accent="success"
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
        <Tile
          accent="info"
          label="Headcount"
          value={k.totalEmployees}
          hint="active employees"
          onClick={canViewEmployees ? () => navigate("/app/employees") : undefined}
        />
        <Tile
          accent="warning"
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
        <Tile
          accent="danger"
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
        <Tile
          accent="primary"
          label="Approvals pending"
          value={canViewLeave ? k.pendingApprovals : "—"}
          hint={canViewLeave ? (k.pendingApprovals > 0 ? "awaiting decision" : "all caught up") : "requires leave:read_all"}
          onClick={canViewLeave ? () => navigate("/app/inbox?tab=needs-action&module=LEAVE") : undefined}
        />
        <Tile
          accent="info"
          label="Open positions"
          value={canViewRecruitment ? k.openPositions : "—"}
          hint={canViewRecruitment ? "active requisitions" : "requires recruitment:read"}
          onClick={canViewRecruitment ? () => navigate("/app/recruitment") : undefined}
        />
      </div>
    </div>
  );
}
