// WorkZen HR — shared load-error copy classification (#34).
//
// Distinguishes connectivity failures (no connection / timeout) from server
// failures and ordinary API/validation errors so InlineErrorMessage and
// DataTable can tell the user whether it's their network or the service.

export type ErrorKind = "network" | "server" | "client" | "unknown";

export interface LoadErrorCopy {
  kind: ErrorKind;
  title: string;
  description: string;
}

type ErrorLike = {
  status?: unknown;
  code?: unknown;
  message?: unknown;
};

const NETWORK_MESSAGE_PATTERN =
  /network error|failed to fetch|networkerror|load failed|timed out|timeout|no internet|internet connection|unreachable|err_internet|err_network|err_connection/i;

const SERVER_MESSAGE_PATTERN =
  /request failed \(5\d\d\)|server error|internal server error|bad gateway|service unavailable|gateway time-?out|unexpected response|something went wrong on our end/i;

/** Classify an error (ApiClientError object, Error, string, or message text). */
export function getErrorKind(error: unknown, fallbackMessage?: string): ErrorKind {
  const obj = error && typeof error === "object" ? (error as ErrorLike) : undefined;
  const status = typeof obj?.status === "number" ? obj.status : undefined;
  const code = typeof obj?.code === "string" ? obj.code : undefined;
  const message =
    typeof obj?.message === "string"
      ? obj.message
      : typeof error === "string"
        ? error
        : (fallbackMessage ?? "");

  if (status === 0 || code === "NETWORK_ERROR" || code === "TIMEOUT") return "network";
  if (status !== undefined && status >= 400 && status < 500) return "client";
  if (status !== undefined && status >= 500) return "server";
  if (code === "INVALID_RESPONSE") return "server";
  if (NETWORK_MESSAGE_PATTERN.test(message)) return "network";
  if (SERVER_MESSAGE_PATTERN.test(message)) return "server";
  return "unknown";
}

export function isNetworkError(error: unknown, fallbackMessage?: string): boolean {
  return getErrorKind(error, fallbackMessage) === "network";
}

export function isServerError(error: unknown, fallbackMessage?: string): boolean {
  return getErrorKind(error, fallbackMessage) === "server";
}

/**
 * Build user-facing error copy. Network and server failures get dedicated
 * titles/descriptions; explicit caller overrides win when supplied.
 */
export function resolveErrorCopy({
  error,
  message,
  defaultTitle = "Something went wrong",
  defaultDescription = "Try again in a moment.",
  titleOverride,
  descriptionOverride,
}: {
  error?: unknown;
  message?: string;
  defaultTitle?: string;
  defaultDescription?: string;
  titleOverride?: string;
  descriptionOverride?: string;
}): LoadErrorCopy {
  const kind = getErrorKind(error, message);
  const obj = error && typeof error === "object" ? (error as { message?: unknown }) : undefined;
  const rawMessage =
    (typeof obj?.message === "string" && obj.message) ||
    (typeof error === "string" ? error : error instanceof Error ? error.message : undefined) ||
    message ||
    "";

  let title = defaultTitle;
  let description = rawMessage.trim() || defaultDescription;

  if (kind === "network") {
    title = "No connection";
    // Keep already-human messages (e.g. "Network unreachable") visible, but
    // replace raw fetch/engine tokens ("Failed to fetch", "Network error")
    // with actionable guidance.
    const isRawToken =
      !rawMessage ||
      /^(network error|networkerror|failed to fetch|load failed|timed out|timeout|request timed out|typeerror: failed to fetch)$/i.test(
        rawMessage.trim(),
      );
    description = isRawToken
      ? "Check your connection and try again. We'll retry automatically when you're back online."
      : rawMessage;
  } else if (kind === "server") {
    title = "Server error";
    description = "Something went wrong on our end. Try again in a moment.";
  }

  return {
    kind,
    title: titleOverride ?? title,
    description: descriptionOverride ?? description,
  };
}
