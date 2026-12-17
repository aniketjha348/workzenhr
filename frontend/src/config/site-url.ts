/**
 * Resolve the canonical public origin used by metadata and crawler assets.
 *
 * Development keeps a clearly non-production placeholder when no domain is
 * configured. Production requires a valid public HTTPS DNS hostname so local,
 * malformed or reserved origins cannot leak into indexed output.
 */
const LOCAL_DEVELOPMENT_ORIGIN = "https://workzenhr.example";
const RESERVED_PRODUCTION_SUFFIXES = [
  ".example",
  ".invalid",
  ".test",
  ".localhost",
  ".local",
] as const;

function configurationError(reason: string): never {
  throw new Error(
    "Invalid NEXT_PUBLIC_BASE_DOMAIN: " +
      reason +
      ". Set it to the public apex domain (for example, workzenhr.in) before building for production.",
  );
}

function isLoopbackHostname(hostname: string): boolean {
  const host = hostname.toLowerCase();
  return host === "localhost" || host === "127.0.0.1" || host === "[::1]" || host === "::1";
}

function isValidHostname(hostname: string): boolean {
  if (!hostname || hostname.length > 253) return false;
  if (hostname.includes(":") || hostname.startsWith(".") || hostname.endsWith(".") || hostname.includes("..")) {
    return false;
  }
  const labels = hostname.split(".");
  if (labels.length < 2) return false;
  const labelPattern = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i;
  const tldPattern = /^(?:[a-z]{2,63}|xn--[a-z0-9-]{1,59})$/i;
  return labels.every((label) => labelPattern.test(label)) && tldPattern.test(labels[labels.length - 1]);
}

export function resolveSiteUrl(rawValue: string | undefined, nodeEnv: string | undefined): string {
  const isProduction = nodeEnv === "production";
  const raw = rawValue?.trim();
  if (!raw) {
    if (isProduction) return configurationError("the value is required in production");
    return LOCAL_DEVELOPMENT_ORIGIN;
  }

  const normalized = raw.replace(/\\/+$/, "");
  const hasScheme = /^[a-z][a-z0-9+.-]*:\/\//i.test(normalized);
  const bareLoopback = /^(localhost|127\\.0\\.0\\.1|\\[::1\\])(:\\d+)?$/i.test(normalized);
  const candidate = hasScheme ? normalized : `${bareLoopback ? "http" : "https"}://${normalized}`;

  let parsed: URL;
  try {
    parsed = new URL(candidate);
  } catch {
    return configurationError("the value is not a valid URL or hostname");
  }

  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
    return configurationError("only HTTP and HTTPS origins are supported");
  }
  if (isProduction && parsed.protocol !== "https:") {
    return configurationError("production origins must use HTTPS");
  }
  if (parsed.username || parsed.password) {
    return configurationError("credentials are not allowed in the origin");
  }
  if (parsed.pathname !== "/" || parsed.search || parsed.hash) {
    return configurationError("paths, query strings and fragments are not allowed");
  }
  if (!parsed.hostname) return configurationError("a hostname is required");

  const hostname = parsed.hostname.toLowerCase();
  if (isProduction) {
    const reserved = RESERVED_PRODUCTION_SUFFIXES.some((suffix) => hostname.endsWith(suffix));
    if (reserved || isLoopbackHostname(hostname)) {
      return configurationError("reserved and local-only hostnames cannot be used in production");
    }
    if (!isValidHostname(hostname)) {
      return configurationError("the hostname is not a valid public domain");
    }
    if (parsed.port) {
      return configurationError("production origins must not include a custom port");
    }
  } else if (!isLoopbackHostname(hostname) && !isValidHostname(hostname)) {
    return configurationError("the hostname is not valid");
  }

  return parsed.origin;
}
