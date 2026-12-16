// Organization section constants — moved verbatim from `SettingsPage.tsx`.

export const INDUSTRY_OPTIONS = [
  "Manufacturing", "Technology", "Financial Services", "Healthcare", "Retail",
  "Education", "Logistics", "Professional Services", "Media", "Other",
];
export const COMPANY_SIZE_OPTIONS = ["1-10", "11-50", "51-200", "201-500", "501-1000", "1000+"];

// IANA zones offered in settings. Business dates (attendance day boundary,
// leave years, payroll cut-off) are computed in this zone; timestamps stay UTC.
export const TIMEZONE_OPTIONS = [
  "Asia/Kolkata",
  "Asia/Dubai",
  "Asia/Singapore",
  "Asia/Tokyo",
  "Europe/London",
  "Europe/Berlin",
  "America/New_York",
  "America/Chicago",
  "America/Denver",
  "America/Los_Angeles",
  "Australia/Sydney",
  "UTC",
];

// Weekday numbers match Tenant.weeklyOffDays / JS getDay(): 0=Sunday..6=Saturday.
export const WEEKDAY_OPTIONS = [
  { value: 0, label: "Sun" },
  { value: 1, label: "Mon" },
  { value: 2, label: "Tue" },
  { value: 3, label: "Wed" },
  { value: 4, label: "Thu" },
  { value: 5, label: "Fri" },
  { value: 6, label: "Sat" },
] as const;

export function sameWeekdaySet(a: readonly number[], b: readonly number[]): boolean {
  const sort = (xs: readonly number[]) => [...xs].sort((x, y) => x - y);
  return JSON.stringify(sort(a)) === JSON.stringify(sort(b));
}
