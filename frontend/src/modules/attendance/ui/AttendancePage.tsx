"use client";

// Attendance page — tabs adapt to permissions: HR sees the live Today board
// and org-wide Records; everyone gets My attendance + Corrections; shift and
// holiday administration appear for managers of those areas.

import { useId } from "react";
import { hasPerm } from "@/shared/permissions/permissions";
import { CalendarCheck } from "lucide-react";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { TodayTab } from "./AttendanceToday";
import { RecordsTab } from "./AttendanceRecords";
import { MyAttendanceTab } from "./AttendanceMe";
import { MyScheduleTab } from "./MySchedule";
import { WfhTab } from "./AttendanceWfh";
import { CorrectionsTab } from "./AttendanceCorrections";
import { ShiftSwapsTab } from "./ShiftSwaps";
import { ShiftsTab } from "./AttendanceShifts";
import { HolidaysTab } from "./AttendanceHolidays";
import { BiometricTab } from "./BiometricTab";

export default function AttendancePage() {
  const tabsId = useId();
  const permissions = usePermissions();
  const session = useTenantSession();

  const readAll = hasPerm(permissions, "attendance:read_all");
  const manageShifts = hasPerm(permissions, "attendance:manage_shifts");
  const manageDevices = hasPerm(permissions, "attendance:manage_devices");
  const manageHolidays = hasPerm(permissions, "attendance:manage_holidays");
  const canRequestWfh = hasPerm(permissions, "attendance:request_wfh");
  const canApproveWfh = hasPerm(permissions, "attendance:approve_wfh");
  const showWfh = canRequestWfh || canApproveWfh;
  // Employee schedule view needs only a linked employee profile (no permission):
  // managers keep their administration surface in the Shifts tab.
  const hasEmployeeProfile = Boolean(session?.user.employeeId);

  // URL Batch 3: main Radix tabs controlled via ?tab= (stripped to the
  // perm-aware default — "today" for read_all, else "me", as before). A
  // seeded tab the user cannot see (or garbage) clamps to that default
  // WITHOUT write-back; the param is retained harmlessly.
  const defaultTab = readAll ? "today" : "me";
  const [tabParam, setTabParam] = useUrlString("tab", defaultTab);
  const tabAllowed =
    tabParam === "records" ||
    tabParam === "me" ||
    (tabParam === "my-schedule" && hasEmployeeProfile) ||
    (tabParam === "wfh" && showWfh) ||
    tabParam === "corrections" ||
    tabParam === "shift-swaps" ||
    (tabParam === "today" && readAll) ||
    (tabParam === "shifts" && manageShifts) ||
    (tabParam === "biometric" && manageDevices) ||
    (tabParam === "holidays" && manageHolidays);
  const tab = tabAllowed ? tabParam : defaultTab;

  if (session && (session.tenant.features.attendance === false || !session.planModules.includes("attendance"))) {
    return (
      <>
        <PageHeader icon={CalendarCheck} animate title="Attendance" description="Daily punches, shifts and corrections." />
        <RestrictedState what="the attendance module (disabled for this workspace)" />
      </>
    );
  }

  const tabs = [
    ...(readAll ? [{ key: "today", label: "Today" }] : []),
    { key: "records", label: "Records" },
    { key: "me", label: "My attendance" },
    ...(hasEmployeeProfile ? [{ key: "my-schedule", label: "My schedule" }] : []),
    ...(showWfh ? [{ key: "wfh", label: "Work from home" }] : []),
    { key: "corrections", label: "Corrections" },
    { key: "shift-swaps", label: "Shift swaps" },
    ...(manageShifts ? [{ key: "shifts", label: "Shifts" }] : []),
    ...(manageHolidays ? [{ key: "holidays", label: "Holidays" }] : []),
    ...(manageDevices ? [{ key: "biometric", label: "Biometric" }] : []),
  ];

  return (
    <>
      <PageHeader
        icon={CalendarCheck}
        title="Attendance"
        description={readAll ? "Live board, records, corrections, shifts and the holiday calendar." : "Your punches, month summary and correction requests."}
      />
      <SegmentedTabs
        tabs={tabs}
        active={tab}
        onChange={(v) => setTabParam(v)}
        idPrefix={tabsId}
        panelMode="active"
        aria-label="Attendance sections"
      />
      <SegmentedTabPanel idPrefix={tabsId} tabKey={tab} activeKey={tab} className="mt-4">
        {tab === "today" && readAll && <TodayTab />}
        {tab === "records" && <RecordsTab />}
        {tab === "me" && <MyAttendanceTab />}
        {tab === "my-schedule" && hasEmployeeProfile && <MyScheduleTab />}
        {tab === "wfh" && showWfh && <WfhTab />}
        {tab === "corrections" && <CorrectionsTab />}
        {tab === "shift-swaps" && <ShiftSwapsTab />}
        {tab === "shifts" && manageShifts && <ShiftsTab />}
        {tab === "holidays" && manageHolidays && <HolidaysTab />}
        {tab === "biometric" && manageDevices && <BiometricTab />}
      </SegmentedTabPanel>
    </>
  );
}
