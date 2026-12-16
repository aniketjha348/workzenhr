"use client";

// Dashboard — KPI band. One bordered metric strip (Zoho People-style):
// uniform tiles separated by hairline dividers instead of six floating cards.
// Per the dashboards guideline: no icons in stat cards, labels never wrap
// (truncate), and the responsive grid uses CONTAINER queries so the band
// adapts to its slot, not the viewport. Two tiles carry a footer: attendance
// gets a 14-day sparkline, absence a share-of-headcount meter. No new
// endpoints — every value comes from OverviewDTO.
import type { ReactNode } from "react";
import { navigate } from "@/components/layout/router.client";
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
}: {
  label: string;
  value: number | string;
  hint: string;
  footer?: ReactNode;
  onClick?: () => void;
  emphasis?: boolean;
}) {
  const body = (
    <div
      className={
        "flex h-full min-h-[92px] flex-col gap-1 p-4 text-left transition-colors " +
        (emphasis ? "bg-primary/[0.03] " : "") +
        (onClick ? "hover:bg-muted/50 " : "")
      }
    >
      <p className="truncate text-2xs font-semibold uppercase tracking-[0.08em] text-muted-foreground">
        {label}
      </p>
      <p className="text-2xl font-semibold leading-8 tracking-tight tabular-nums">{value}</p>
      <p className="mt-auto truncate text-2xs text-muted-foreground">{hint}</p>
      {footer}
    </div>
  );

  return onClick ? (
    <button
      className="block h-full w-full focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring"
      onClick={onClick}
      aria-label={`${label} — open`}
    >
      {body}
    </button>
  ) : (
    body
  );
}

export function DashboardKpis({ data, canViewRecruitment, canViewLeave }: { data: OverviewDTO; canViewRecruitment: boolean; canViewLeave: boolean }) {
  const k = data.kpis;
  const attendanceRate = share(k.presentToday, k.totalEmployees);
  const absenceRate = share(k.absentToday, k.totalEmployees);
  const presentTrend = data.attendanceTrend.slice(-14).map((d) => d.present);

  return (
    <div className="@container">
      <div className="grid grid-cols-2 divide-x divide-y overflow-hidden rounded-lg border bg-card shadow-card @lg:grid-cols-3 @3xl:grid-cols-6 @3xl:divide-y-0">
        <Tile
          emphasis
          label="Present today"
          value={k.presentToday}
          hint={`${attendanceRate}% of ${k.totalEmployees}`}
          footer={
            <div className="text-success">
              <MomentumSparkline values={presentTrend} height={24} label="Present headcount, last 14 days" />
            </div>
          }
        />
        <Tile label="Headcount" value={k.totalEmployees} hint="active employees" />
        <Tile label="On leave" value={k.onLeaveToday} hint="approved today" />
        <Tile
          label="Absent"
          value={k.absentToday}
          hint="unmarked / no-show"
          footer={
            <div
              role="meter"
              aria-valuenow={absenceRate}
              aria-valuemin={0}
              aria-valuemax={100}
              aria-label={`Absence rate: ${absenceRate}%`}
              className="h-1.5 w-full overflow-hidden rounded-full bg-muted"
            >
              <div className="h-full rounded-full bg-danger/70" style={{ width: `${Math.min(absenceRate, 100)}%` }} />
            </div>
          }
        />
        <Tile
          label="Approvals pending"
          value={canViewLeave ? k.pendingApprovals : "—"}
          hint={canViewLeave ? (k.pendingApprovals > 0 ? "awaiting decision" : "all caught up") : "requires leave:read_all"}
          onClick={canViewLeave ? () => navigate("/app/leave") : undefined}
        />
        <Tile
          label="Open positions"
          value={canViewRecruitment ? k.openPositions : "—"}
          hint={canViewRecruitment ? "active requisitions" : "requires recruitment:read"}
          onClick={canViewRecruitment ? () => navigate("/app/recruitment") : undefined}
        />
      </div>
    </div>
  );
}
