export const WORKZEN_EVENTS = {
  TENANT_CHANGED: "workzen:tenant-changed",
  NOTIFICATION_RECEIVED: "workzen:notification-received",
  PAYROLL_RUN_UPDATED: "workzen:payroll-run-updated",
  LEAVE_REQUEST_UPDATED: "workzen:leave-request-updated",
  ATTENDANCE_PUNCHED: "workzen:attendance-punched",
} as const;

export type WorkZenEventName = (typeof WORKZEN_EVENTS)[keyof typeof WORKZEN_EVENTS];
