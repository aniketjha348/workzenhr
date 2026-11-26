// Simulated GPS coordinates for mobile punch attendance (real devices use expo-location).
export const PUNCH_LOCATION = {
  latitude: 28.5355,
  longitude: 77.391,
  address: "DLF Cyber City, Tower B, Gurugram, HR",
} as const

// Error copy used by the ESS dashboard.
export const HOME_ERRORS = {
  load: "Failed to load dashboard data",
  punch: "Could not record punch",
} as const