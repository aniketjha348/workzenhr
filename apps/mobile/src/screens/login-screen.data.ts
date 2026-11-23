// Dev-only demo credential presets used by the login screen.
export const DEMO_CREDENTIALS = {
  sms: { workspace: "acme", identifier: "9991488166" },
  email: { workspace: "technova", identifier: "owner@technova.com" },
} as const

// Validation messages for login form fields.
export const FIELD_ERRORS = {
  workspace: "Enter your organization workspace",
  identifier: "Please enter your mobile phone number or email",
  otpLength: "Please enter the 6-digit verification code",
  credentials: "Please enter your email and password",
} as const