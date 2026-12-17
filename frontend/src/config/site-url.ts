/**
 * Resolve the canonical public origin used by metadata and crawler assets.
 *
 * Local development keeps a clearly non-production placeholder when no
 * domain is configured. Production must opt in to a valid HTTPS public origin;
 * placeholder domains are rejected so they cannot leak into indexed output.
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

export function resolveSiteUrl(
  rawValue: string | undefined,
  nodeEnv: string | undefined,
): string {
  const isProduction = nodeEnv === "production";
  const raw = rawValue?.trim();

  if (!raw) {
    if (isProduction) {
      return configurationError("the value is required in production");
    }
    return LOCAL_DEVELOPMENT_ORIGIN;
  }

  // Treat a bare hostname as HTTPS. Strip only trailing slashes; other paths,
  // query strings and fragments are rejected below rather than silently
  // producing an origin different from the operator's intended value.
  const normalized = raw.replace(/\/+$/, "");
  const candidate = /^https?:\/\//i.test(normalized)
    ? normalized
    : "https://" + normalized;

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

  if (!parsed.hostname) {
    return configurationError("a hostname is required");
  }

  if (isProduction) {
    const hostname = parsed.hostname.toLowerCase();
    const isReservedHost = RESERVED_PRODUCTION_SUFFIXES.some((suffix) =>
      hostname.endsWith(suffix),
    );

    if (isReservedHost || hostname === "localhost") {
      return configurationError("reserved and local-only hostnames cannot be used in production");
    }

    if (parsed.port) {
      return configurationError("production origins must not include a custom port");
    }
  }

  return parsed.origin;
}
