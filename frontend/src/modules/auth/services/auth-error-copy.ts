import { ApiClientError } from "@/shared/middleware/client-api.client";

/**
 * User-facing copy for authentication failures.
 *
 * Auth surfaces must never render the backend's own message: a message that
 * distinguishes "no account for this email" from "wrong password" (disabled
 * user, unverified email, unknown address) turns the form into an account
 * existence oracle. Every 401/403 collapses to one sentence regardless of
 * cause, and unknown errors get a generic retry line. Codes that carry a
 * deliberate, safe meaning for the flow (MFA_REQUIRED, EMAIL_OTP_REQUIRED) are
 * handled by the caller before this runs; a rejected code on that second step
 * goes through {@link secondFactorErrorMessage}.
 */
export type AuthSurface = "login" | "signup" | "reset";

const GENERIC = "Something went wrong. Please try again.";
const UNREACHABLE = "We couldn't reach the server. Check your connection and try again.";
const UNAVAILABLE = "The service is temporarily unavailable. Try again in a moment.";
const TOO_MANY = "Too many attempts. Wait a few minutes and try again.";
const LOCKED =
  "This account is temporarily locked. Try again later or contact your workspace administrator.";
const SIGNUP_NEUTRAL =
  "We couldn't create the workspace with those details. Check the values and try again.";
const RESET_PASSWORD_RULE =
  "Choose a password you haven't used before. Use at least 8 characters with letters and numbers.";
const SECOND_FACTOR_INCORRECT = "That code is incorrect. Try again.";

export function authErrorMessage(err: unknown, surface: AuthSurface = "login"): string {
  if (!(err instanceof ApiClientError)) {
    return GENERIC;
  }
  // status 0 means the request failed before any HTTP response: network error
  // or timeout. It must not fall through to a surface's validation copy.
  if (err.status === 0) {
    return UNREACHABLE;
  }
  if (err.status === 401 || err.status === 403) {
    return surface === "login"
      ? "Email or password is incorrect."
      : "That didn't work. Check your details and try again.";
  }
  if (err.status === 429) {
    return TOO_MANY;
  }
  if (err.status === 423) {
    return LOCKED;
  }
  if (err.status >= 500) {
    return UNAVAILABLE;
  }
  if (surface === "signup") {
    // Signup must not confirm whether an address is already registered, so
    // non-specific 4xx answers stay neutral even though the backend may know
    // which field failed.
    return SIGNUP_NEUTRAL;
  }
  if (surface === "reset" && err.status === 422) {
    // The reset token was valid; the chosen password failed the strength or
    // reuse rule. Fixed copy keeps the backend's wording off the page.
    return RESET_PASSWORD_RULE;
  }
  return GENERIC;
}

/**
 * Copy for a rejected second-factor step (authenticator code or emailed code).
 * The step is only revealed after the password was accepted, so a wrong code
 * may be named as such without confirming account state. Rate limits, outages
 * and unknown failures keep the standard mapping.
 */
export function secondFactorErrorMessage(err: unknown): string {
  if (err instanceof ApiClientError && (err.status === 401 || err.status === 403)) {
    return SECOND_FACTOR_INCORRECT;
  }
  return authErrorMessage(err, "login");
}
