"use client";

// Attendance page — tabs adapt to permissions: HR sees the live Today board
// and org-wide Records; everyone gets My attendance + Corrections; shift and
// holiday administration appear for managers of those areas.

import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { TodayTab } from "./AttendanceToday";
import { RecordsTab } from "./AttendanceRecords";
import { MyAttendanceTab } from "./AttendanceMe";
import { CorrectionsTab } from "./AttendanceCorrections";
import { ShiftSwapsTab } from "./ShiftSwaps";
import { ShiftsTab } from "./AttendanceShifts";
import { HolidaysTab } from "./AttendanceHolidays";
import { BiometricTab } from "./BiometricTab";

export default function AttendancePage() {
  const permissions = usePermissions();
  const session = useTenantSession();

  const readAll = hasPerm(permissions, "attendance:read_all");
  const manageShifts = hasPerm(permissions, "attendance:manage_shifts");
  const manageDevices = hasPerm(permissions, "attendance:manage_devices");
  const manageHolidays = hasPerm(permissions, "attendance:manage_holidays");

  // URL Batch 3: main Radix tabs controlled via ?tab= (stripped to the
  // perm-aware default — "today" for read_all, else "me", as before). A
  // seeded tab the user cannot see (or garbage) clamps to that default
  // WITHOUT write-back; the param is retained harmlessly.
  const defaultTab = readAll ? "today" : "me";
  const [tabParam, setTabParam] = useUrlString("tab", defaultTab);
  const tabAllowed =
    tabParam === "records" ||
    tabParam === "me" ||
    tabParam === "corrections" ||
    tabParam === "shift-swaps" ||
    (tabParam === "today" && readAll) ||
    (tabParam === "shifts" && manageShifts) ||
    (tabParam === "biometric" && manageDevices) ||
    (tabParam === "holidays" && manageHolidays);
  const tab = tabAllowed ? tabParam : defaultTab;

  if (session?.tenant.features.attendance === false) {
    return (
      <>
        <PageHeader title="Attendance" description="Daily punches, shifts and corrections." />
        <RestrictedState what="the attendance module (disabled for this workspace)" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        title="Attendance"
        description={readAll ? "Live board, records, corrections, shifts and the holiday calendar." : "Your punches, month summary and correction requests."}
      />
      <Tabs value={tab} onValueChange={(v) => setTabParam(v)}>
        <TabsList className="h-auto flex-wrap">
          {readAll && <TabsTrigger value="today">Today</TabsTrigger>}
          <TabsTrigger value="records">Records</TabsTrigger>
          <TabsTrigger value="me">My attendance</TabsTrigger>
          <TabsTrigger value="corrections">Corrections</TabsTrigger>
          <TabsTrigger value="shift-swaps">Shift swaps</TabsTrigger>
          {manageShifts && <TabsTrigger value="shifts">Shifts</TabsTrigger>}
          {manageHolidays && <TabsTrigger value="holidays">Holidays</TabsTrigger>}
          {manageDevices && <TabsTrigger value="biometric">Biometric</TabsTrigger>}
        </TabsList>
        {readAll && (
          <TabsContent value="today" className="mt-4">
            <TodayTab />
          </TabsContent>
        )}
        <TabsContent value="records" className="mt-4">
          <RecordsTab />
        </TabsContent>
        <TabsContent value="me" className="mt-4">
          <MyAttendanceTab />
        </TabsContent>
        <TabsContent value="corrections" className="mt-4">
          <CorrectionsTab />
        </TabsContent>
        <TabsContent value="shift-swaps" className="mt-4">
          <ShiftSwapsTab />
        </TabsContent>
        {manageShifts && (
          <TabsContent value="shifts" className="mt-4">
            <ShiftsTab />
          </TabsContent>
        )}
        {manageHolidays && (
          <TabsContent value="holidays" className="mt-4">
            <HolidaysTab />
          </TabsContent>
        )}
        {manageDevices && (
          <TabsContent value="biometric" className="mt-4">
            <BiometricTab />
          </TabsContent>
        )}
      </Tabs>
    </>
  );
}
