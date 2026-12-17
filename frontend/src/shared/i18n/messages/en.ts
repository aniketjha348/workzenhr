// English source catalogue (issue #43/#48). Every other locale is a partial
// translation of this object, so a missing key always falls back to English.
// Group keys by surface: common.*, auth.*, ess.*.

export const en = {
  // -- shared ------------------------------------------------------------
  "common.tryAgain": "Try again",
  "common.cancel": "Cancel",
  "common.save": "Save",
  "common.loading": "Loading…",

  // -- authentication ----------------------------------------------------
  "auth.login.title": "Sign in to your workspace",
  "auth.login.description": "Enter your credentials to continue.",
  "auth.login.workEmail": "Work email",
  "auth.login.password": "Password",
  "auth.login.signIn": "Sign in",
  "auth.login.verifyAndSignIn": "Verify & sign in",
  "auth.login.forgotPassword": "Forgot password?",
  "auth.login.totpLabel": "Authenticator code",
  "auth.login.totpHelp": "Open your authenticator app and enter the current code to finish signing in.",
  "auth.login.welcomeBack": "Welcome back",
  "auth.login.failedTitle": "Couldn't sign in",
  "auth.login.sessionExpiredTitle": "Session expired",
  "auth.login.sessionExpiredBody": "Your session expired. Sign in again to continue.",
  "auth.login.emailInvalid": "Enter a valid email address.",
  "auth.login.passwordRequired": "Enter your password.",
  "auth.login.genericError": "Something went wrong. Please try again.",

  // -- password reset ----------------------------------------------------
  "auth.reset.requestTitle": "Reset your password",
  "auth.reset.requestDescription": "Enter the email tied to your account and we'll send you a reset link.",
  "auth.reset.sendLink": "Send reset link",
  "auth.reset.checkEmail": "Check your email",
  "auth.reset.checkEmailBody": "If an account exists for {email}, we've sent password reset instructions. The link expires in 30 minutes and can be used once.",
  "auth.reset.useDifferentEmail": "Use a different email",
  "auth.reset.backToSignIn": "Back to sign in",
  "auth.reset.failedSendTitle": "Couldn't send the link",
  "auth.reset.chooseTitle": "Choose a new password",
  "auth.reset.chooseDescription": "Pick a password you haven't used before. You'll be signed out everywhere after it changes.",
  "auth.reset.newPassword": "New password",
  "auth.reset.confirmPassword": "Confirm new password",
  "auth.reset.submit": "Reset password",
  "auth.reset.strength": "Password strength",
  "auth.reset.strengthHint": "At least 8 characters, with letters and numbers.",
  "auth.reset.hint": "At least 8 characters, with letters and numbers.",
  "auth.reset.showPasswords": "Show passwords",
  "auth.reset.hidePasswords": "Hide passwords",
  "auth.reset.invalidTitle": "Reset link invalid or expired",
  "auth.reset.invalidDescription": "Reset links are single-use and expire 30 minutes after they are sent.",
  "auth.reset.invalidAlertTitle": "We couldn't verify this link",
  "auth.reset.invalidAlertBody": "This password reset link is invalid or has expired. Request a new link to continue.",
  "auth.reset.requestNewLink": "Request a new link",
  "auth.reset.success": "Password reset. Sign in with your new password.",
  "auth.reset.failedTitle": "Couldn't reset the password",
  "auth.reset.mismatch": "Passwords do not match.",
  "auth.reset.tooShort": "Use at least 8 characters.",
  "auth.reset.tooLong": "Use at most 72 characters.",
  "auth.reset.letterRequired": "Include at least one letter.",
  "auth.reset.digitRequired": "Include at least one number.",
  "auth.reset.confirmRequired": "Re-enter the new password.",

  // -- employee self-service ---------------------------------------------
  "ess.greeting.morning": "Good morning",
  "ess.greeting.afternoon": "Good afternoon",
  "ess.greeting.evening": "Good evening",
  "ess.title": "My workspace",
  "ess.tabs.overview": "Overview",
  "ess.tabs.taxBenefits": "Tax & benefits",
  "ess.tabs.security": "Security",
  "ess.checkIn.title": "Today's attendance",
  "ess.checkIn.checkIn": "Check in",
  "ess.checkIn.checkOut": "Check out",
  "ess.balances.title": "Leave balances",
  "ess.requests.title": "My requests",
  "ess.payslips.title": "Payslips",
  "ess.mfa.title": "Security",

  // -- account preferences (language control) ----------------------------
  "prefs.language.title": "Language",
  "prefs.language.description": "Applies to supported screens. Untranslated text stays in English.",
  "prefs.language.english": "English",
  "prefs.language.hindi": "हिन्दी",
} as const;

export type MessageKey = keyof typeof en;
