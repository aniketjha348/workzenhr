import { ApiClientError } from "@/shared/middleware/client-api.client";

/**
 * Fixed user-facing copy for public, unauthenticated surfaces (demo request,
 * careers, contractor portal, offer and preboarding links).
 *
 * These pages must never render the backend's own message: it can confirm
 * whether an email already applied, distinguish invalid links from unknown
 * records, or expose internal details. Callers pass copy that fits their
 * screen; rate limits, lockouts and outages get shared fixed sentences.
 */
export function publicErrorMessage(
  err: unknown,
  fallback = "Something went wrong. Please try again in a moment.",
): string {
  if (!(err instanceof ApiClientError)) {
    return fallback;
  }
  if (err.status === 0) {
    return "We couldn't reach the server. Check your connection and try again.";
  }
  if (err.status === 429) {
    return "Too many attempts. Wait a few minutes and try again.";
  }
  if (err.status === 423) {
    return "This is temporarily locked. Try again later.";
  }
  if (err.status >= 500) {
    return "The service is temporarily unavailable. Try again in a moment.";
  }
  // 4xx answers stay on the caller's fixed copy: 401/403/404 must not confirm
  // whether a link, token or email exists, and 409 must not confirm an
  // existing application or account.
  return fallback;
}
