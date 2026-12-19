// WorkZen HR — Attendance module query keys (single source of truth).
//
// All attendance caches live under the single `["att"]` root, so
// `attendanceKeys.all` invalidates the whole module; narrower keys
// (`recordsRoot`, `holidaysRoot`, `shiftSwapsRoot`, `biometricRoot`) target
// one family across its filter/page variants.

export interface AttendanceRecordsKeyInput {
  from: string;
  to: string;
  status: string;
  /** `readAll ? employeeId : "self"` — the effective scope of the query. */
  scope: string;
  page: number;
}

export const attendanceKeys = {
  all: ["att"] as const,

  // Records & boards
  recordsRoot: () => [...attendanceKeys.all, "records"] as const,
  records: (q: AttendanceRecordsKeyInput) =>
    [...attendanceKeys.all, "records", q.from, q.to, q.status, q.scope, q.page] as const,
  today: (date: string, page: number) => [...attendanceKeys.all, "today", date, page] as const,
  todaySummary: (date: string) => [...attendanceKeys.all, "today-summary", date] as const,
  me: (month: string) => [...attendanceKeys.all, "me", month] as const,
  ownRecent: () => [...attendanceKeys.all, "own-recent"] as const,

  // Corrections
  corrections: (status: string, page: number) =>
    [...attendanceKeys.all, "corrections", status, page] as const,
  correctionPreview: (attendanceId: string, checkIn: string, checkOut: string) =>
    [...attendanceKeys.all, "corrections", "preview", attendanceId, checkIn, checkOut] as const,

  // Work from home
  wfhRoot: () => [...attendanceKeys.all, "wfh"] as const,
  wfhRequests: (scope: string, status: string, page: number) =>
    [...attendanceKeys.all, "wfh", "requests", scope, status, page] as const,
  wfhPolicy: () => [...attendanceKeys.all, "wfh", "policy"] as const,

  // Holidays
  holidaysRoot: () => [...attendanceKeys.all, "holidays"] as const,
  holidays: (year: string) => [...attendanceKeys.all, "holidays", year] as const,

  // Payroll period locks (attendance edits after cut-off)
  periodLocks: (from: string, to: string) =>
    [...attendanceKeys.all, "period-locks", from, to] as const,

  // Shifts, assignments, swaps
  shifts: () => [...attendanceKeys.all, "shifts"] as const,
  myScheduleRoot: () => [...attendanceKeys.all, "my-schedule"] as const,
  mySchedule: (from: string | null, to: string | null) =>
    [...attendanceKeys.all, "my-schedule", from ?? "today", to ?? "default"] as const,
  shiftAssignmentsRoot: () => [...attendanceKeys.all, "shift-assignments"] as const,
  shiftAssignments: (page?: number, filters = "all") =>
    page === undefined
      ? attendanceKeys.shiftAssignmentsRoot()
      : ([...attendanceKeys.all, "shift-assignments", page, filters] as const),
  shiftRoster: (from: string, to: string) =>
    [...attendanceKeys.all, "shift-roster", from, to] as const,
  shiftSwapsRoot: () => [...attendanceKeys.all, "shift-swaps"] as const,
  shiftSwaps: (status: string, page: number) =>
    [...attendanceKeys.all, "shift-swaps", status, page] as const,
  assignmentDialogOrganization: () =>
    [...attendanceKeys.all, "assignment-dialog", "organization"] as const,

  // Biometric devices
  biometricRoot: () => [...attendanceKeys.all, "biometric"] as const,
  biometricDashboard: () => [...attendanceKeys.all, "biometric", "dashboard"] as const,
  biometricModels: () => [...attendanceKeys.all, "biometric", "models"] as const,
  biometricDevices: () => [...attendanceKeys.all, "biometric", "devices"] as const,
  biometricConnectors: () => [...attendanceKeys.all, "biometric", "connectors"] as const,
  biometricFailedEvents: () => [...attendanceKeys.all, "biometric", "events-failed"] as const,
  biometricUnmappedEvents: () => [...attendanceKeys.all, "biometric", "events-unmapped"] as const,
  biometricMappings: (deviceId: string) =>
    [...attendanceKeys.all, "biometric", "mappings", deviceId] as const,
} as const;

// Keys owned by other modules that attendance screens read. Byte-identical to
// the owners' keys so their invalidations still warm these caches.
export const attendanceSharedKeys = {
  tenantSettings: () => ["tenant-settings"] as const,
  /** Approvals-owned inbox key, byte-identical to approvalKeys.inbox(). */
  approvalsInbox: () => ["approvals-inbox"] as const,
} as const;
