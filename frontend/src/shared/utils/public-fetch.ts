import { ApiClientError } from "@/shared/middleware/client-api.client";

// Public, unauthenticated API helper for token- and link-based pages
// (/contractor, /offers/[id], /preboarding/[id]). Mirrors the ApiClientError
// shape of the main client so callers can use publicErrorMessage(), while
// staying independent of cookies, CSRF and session state. Every request is
// bounded so submit buttons never spin forever on a hung connection.

const REQUEST_TIMEOUT_MS = 30_000;

interface PublicEnvelope<T> {
  success?: boolean;
  data?: T;
  error?: string | null;
  errorCode?: string | null;
}

export async function publicFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  let res: Response;
  try {
    res = await fetch(path, {
      ...init,
      signal: init.signal ?? AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
  } catch (err) {
    if (err instanceof DOMException && err.name === "AbortError") {
      throw err;
    }
    if (err instanceof DOMException && err.name === "TimeoutError") {
      throw new ApiClientError(0, "TIMEOUT", "Request timed out.");
    }
    throw new ApiClientError(0, "NETWORK_ERROR", "Network error.");
  }

  const json = (await res.json().catch(() => null)) as PublicEnvelope<T> | null;
  if (!res.ok || !json || json.success === false) {
    const message =
      typeof json?.error === "string" && json.error
        ? json.error
        : `Request failed (${res.status}).`;
    const code =
      typeof json?.errorCode === "string" && json.errorCode ? json.errorCode : "HTTP_ERROR";
    // The backend message stays on the error object for logging only; screens
    // render publicErrorMessage() so it never reaches the page.
    throw new ApiClientError(res.status, code, message);
  }
  return json.data as T;
}
