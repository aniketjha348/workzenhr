// WorkZen HR — Leave module query keys (single source of truth).
//
// Every leave query/mutation goes through this factory so one
// `leaveKeys.all` invalidation reaches balances, requests, types, calendar
// and blackouts, while narrower keys (calendar month, history status) let a
// caller target one cache without refetching the whole module.

export const leaveKeys = {
  all: ["leave"] as const,
  types: () => [...leaveKeys.all, "types"] as const,
  balances: () => [...leaveKeys.all, "balances"] as const,
  requests: () => [...leaveKeys.all, "requests"] as const,
  myRequests: () => [...leaveKeys.requests(), "mine"] as const,
  allRequests: (status: string) => [...leaveKeys.requests(), "all", status] as const,
  calendar: (month: string) => [...leaveKeys.all, "calendar", month] as const,
  blackouts: () => [...leaveKeys.all, "blackouts"] as const,
  preview: (input: unknown) => [...leaveKeys.requests(), "preview", input] as const,
} as const;

// Keys owned by other modules that leave screens read. Kept byte-identical to
// the owners' keys so their invalidations still warm these caches.
export const leaveSharedKeys = {
  holidays: (year: string) => ["att", "holidays", year] as const,
  tenantSettings: () => ["tenant-settings"] as const,
  organization: () => ["tenant", "organization"] as const,
} as const;
