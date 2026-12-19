"use client";

// WorkZen HR — typed fetch wrapper for the browser.
// All requests use relative URLs (same-origin) with cookie credentials.

/** CSRF double-submit: the backend sets a readable cookie; mutations echo it. */
const CSRF_COOKIE = "workzenhr_csrf";
const CSRF_HEADER = "X-CSRF-Token";

function readCookie(name: string): string | null {
  if (typeof document === "undefined") return null;
  const match = document.cookie
    .split(";")
    .map((part) => part.trim())
    .find((part) => part.startsWith(`${name}=`));
  if (!match) return null;
  try {
    return decodeURIComponent(match.slice(name.length + 1)) || null;
  } catch {
    // A malformed cookie value must not break the error taxonomy of every request.
    return null;
  }
}

const UNSAFE_METHODS = new Set(["POST", "PATCH", "PUT", "DELETE"]);

export class ApiClientError extends Error {
  constructor(
    public status: number,
    public code: string,
    message: string,
    public details?: unknown
  ) {
    super(message);
    this.name = "ApiClientError";
  }
}

async function request<T>(
  method: "GET" | "POST" | "PATCH" | "PUT" | "DELETE",
  url: string,
  body?: unknown,
  opts?: { formData?: FormData; signal?: AbortSignal }
): Promise<T> {
  // Bound every request: a hung connection must not spin submit buttons
  // forever (callers only reset loading state in `finally`). When the caller
  // supplies a signal (e.g. TanStack Query cancellation), combine both so
  // either one aborts the fetch.
  const timeoutSignal = AbortSignal.timeout(30_000);
  const callerSignal = opts?.signal;
  const signal = callerSignal
    ? typeof AbortSignal.any === "function"
      ? AbortSignal.any([callerSignal, timeoutSignal])
      : callerSignal
    : timeoutSignal;
  // Cookie-authenticated mutations need the CSRF double-submit header; the
  // backend rejects a cookie-auth POST/PATCH/PUT/DELETE without it (403).
  const headers: Record<string, string> = {};
  if (!opts?.formData) headers["Content-Type"] = "application/json";
  if (UNSAFE_METHODS.has(method)) {
    const csrf = readCookie(CSRF_COOKIE);
    if (csrf) headers[CSRF_HEADER] = csrf;
  }
  let res: Response;
  try {
    res = await fetch(url, {
      method,
      headers,
      body: opts?.formData ?? (body !== undefined ? JSON.stringify(body) : undefined),
      credentials: "same-origin",
      signal,
    });
  } catch (err) {
    if (err instanceof DOMException && err.name === "AbortError") {
      throw err;
    }
    if (err instanceof DOMException && err.name === "TimeoutError") {
      throw new ApiClientError(0, "TIMEOUT", "Request timed out — check your connection and try again.");
    }
    throw new ApiClientError(0, "NETWORK_ERROR", "Network error — check your connection and try again.");
  }

  const contentType = res.headers.get("content-type") ?? "";
  if (!contentType.includes("application/json")) {
    if (!res.ok) throw new ApiClientError(res.status, "HTTP_ERROR", `Request failed (${res.status}).`);
    // A 200 without JSON used to resolve to `undefined`, which surfaced as
    // TanStack's cryptic "Query data cannot be undefined" error. Fail loudly
    // instead: every JSON API method promises a parsed body.
    throw new ApiClientError(res.status, "INVALID_RESPONSE", "The server returned an unexpected response. Please retry.");
  }

  const json = (await res.json()) as {
    success?: boolean;
    data?: unknown;
    error?: string | { code: string; message: string; details?: unknown };
    errorCode?: string | null;
    details?: unknown;
  };
  if (!res.ok) {
    // Global session-expiry hook (ported from WorkZenHR web): app-root
    // listens and transitions to the signed-out state instead of leaving
    // every widget showing stale errors. Auth endpoints excluded (their
    // 401s are expected wrong-credential responses, handled by the form).
    if (res.status === 401 && !url.includes("/auth/") && typeof window !== "undefined") {
      window.dispatchEvent(new CustomEvent("mhr:unauthorized"));
    }
    // Backend envelope: error is a plain string, code lives top-level in
    // errorCode. Older object-shaped errors are still tolerated.
    const errorObj = typeof json?.error === "object" ? json.error : undefined;
    throw new ApiClientError(
      res.status,
      json?.errorCode ?? errorObj?.code ?? "HTTP_ERROR",
      typeof json?.error === "string" ? json.error : errorObj?.message ?? "Request failed.",
      errorObj?.details ?? json?.details
    );
  }
  // Backend wraps payloads in {success, data, error, errorCode}; every
  // caller in this app types results as the bare payload, so unwrap here.
  // Non-envelope bodies (raw arrays/objects) pass through unchanged.
  if (json && typeof json === "object" && "success" in json && "data" in json) {
    return json.data as T;
  }
  return json as T;
}

export const api = {
  get: <T>(url: string, signal?: AbortSignal) => request<T>("GET", url, undefined, { signal }),
  post: <T>(url: string, body?: unknown, signal?: AbortSignal) => request<T>("POST", url, body, { signal }),
  patch: <T>(url: string, body?: unknown, signal?: AbortSignal) => request<T>("PATCH", url, body, { signal }),
  put: <T>(url: string, body?: unknown, signal?: AbortSignal) => request<T>("PUT", url, body, { signal }),
  del: <T>(url: string, body?: unknown, signal?: AbortSignal) => request<T>("DELETE", url, body, { signal }),
  postForm: <T>(url: string, formData: FormData) => request<T>("POST", url, undefined, { formData }),

  /** Download a file (CSV exports, documents) with a friendly filename. */
  async download(url: string, filename: string) {
    const res = await fetch(url, { credentials: "same-origin" });
    if (!res.ok) {
      throw await downloadError(res);
    }
    saveBlob(await res.blob(), filename);
  },

  /**
   * POST a JSON body and download the response as a file (CSV exports that
   * need a full report definition, which is too large for a query string).
   */
  async downloadPost(url: string, body: unknown, filename: string) {
    const headers: Record<string, string> = { "Content-Type": "application/json" };
    const csrf = readCookie(CSRF_COOKIE);
    if (csrf) headers[CSRF_HEADER] = csrf;
    const res = await fetch(url, {
      method: "POST",
      headers,
      body: JSON.stringify(body),
      credentials: "same-origin",
    });
    if (!res.ok) {
      throw await downloadError(res);
    }
    saveBlob(await res.blob(), filename);
  },
};

async function downloadError(res: Response): Promise<ApiClientError> {
  let message = `Download failed (${res.status}).`;
  try {
    const json = await res.json();
    if (typeof json?.error === "string") message = json.error;
    else if (json?.error?.message) message = json.error.message;
  } catch {
    /* not json */
  }
  return new ApiClientError(res.status, "DOWNLOAD_FAILED", message);
}

function saveBlob(blob: Blob, filename: string) {
  const link = document.createElement("a");
  link.href = URL.createObjectURL(blob);
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  // Revoke on a tick: revoking synchronously after click() can cancel
  // the download in some browsers.
  const href = link.href;
  window.setTimeout(() => URL.revokeObjectURL(href), 1000);
}
