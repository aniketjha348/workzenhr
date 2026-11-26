// Shared types for the organization modules.
export interface DeptRow { id: string; name: string; description: string | null; employeeCount: number; head: { firstName: string; lastName: string } | null }
export interface DesigRow { id: string; title: string; level: number; employeeCount: number; department: { name: string } | null }
export interface ShiftRow { id: string; name: string; startTime: string; endTime: string; breakMinutes: number; graceMinutes: number }
export interface HolidayRow { id: string; name: string; date: string; type: string }

export interface TeamUserRow {
  id: string; email: string; name: string; role: string; status: string; lastLoginAt: string | null
  employee: { firstName: string; lastName: string; employeeCode: string } | null; hasPendingInvite: boolean
}

export interface SettingsData {
  tenant: { name: string; slug: string; ownerEmail: string; branding: { logoText?: string } }
  settings: {
    workHoursPerDay?: number; weekStart?: string; workDays?: string[]; fiscalYearStart?: string; address?: string; employeeCodePrefix?: string
    gstin?: string | null; gstState?: string | null; allowHolidayPunch?: boolean; requireSelfiePunch?: boolean
    geofence?: { name?: string; latitude?: number; longitude?: number; radiusMeters?: number } | Array<{ name?: string; latitude?: number; longitude?: number; radiusMeters?: number }> | null
  }
}
