"use client";

// Login redirect + session-expiry helpers shared by the tenant and platform
// sign-in pages. Keeping `next` handling here ensures both surfaces reject
// off-site or login-loop redirect targets the same way.

/** Accept only a same-origin relative path that is not itself a login page. */
export function safeNextPath(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed.startsWith("/") || trimmed.startsWith("//") || trimmed.includes("\\")) {
    return null;
  }
  const pathOnly = trimmed.split(/[?#]/, 1)[0];
  if (pathOnly === "/login" || pathOnly === "/admin/login") return null;
  return trimmed;
}

/** Read the sanitized post-login return path from the current URL. */
export function readLoginNext(): string | null {
  if (typeof window === "undefined") return null;
  return safeNextPath(new URLSearchParams(window.location.search).get("next"));
}

/** True when the login page was reached after a mid-session 401 expiry. */
export function readSessionExpired(): boolean {
  if (typeof window === "undefined") return false;
  return new URLSearchParams(window.location.search).get("reason") === "expired";
}
