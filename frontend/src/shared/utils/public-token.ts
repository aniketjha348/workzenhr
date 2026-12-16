// One-time public link tokens (offer / preboarding / contractor portal).
//
// The token travels in the URL *fragment* (`#t=<token>`), never the query
// string: browsers do not send fragments to servers, so proxy/CDN access logs
// and the Referer header no longer capture the bearer token on the first
// request. Older links that still carry `?t=` (or `?token=`) keep working
// through the query fallback and are scrubbed from the address bar/history
// as soon as the page reads them.

function hashParams(): URLSearchParams {
  const raw = window.location.hash.startsWith("#")
    ? window.location.hash.slice(1)
    : window.location.hash;
  return new URLSearchParams(raw);
}

/** Reads the token from `#t=` / `#token=` first, falling back to the legacy query params. */
export function readPublicToken(): string {
  if (typeof window === "undefined") return "";
  const fromHash = hashParams();
  const hashToken = fromHash.get("t") ?? fromHash.get("token");
  if (hashToken) return hashToken;
  const query = new URLSearchParams(window.location.search);
  return query.get("t") ?? query.get("token") ?? "";
}

/** Removes any token parameter from both the query string and the fragment, in place. */
export function scrubPublicToken(): void {
  if (typeof window === "undefined") return;
  const url = new URL(window.location.href);
  url.searchParams.delete("t");
  url.searchParams.delete("token");
  if (url.hash) {
    const hash = new URLSearchParams(url.hash.slice(1));
    if (hash.has("t") || hash.has("token")) {
      hash.delete("t");
      hash.delete("token");
      const rest = hash.toString();
      url.hash = rest ? `#${rest}` : "";
    }
  }
  const cleaned = `${url.pathname}${url.search}${url.hash === "#" ? "" : url.hash}`;
  window.history.replaceState({}, "", cleaned);
}

/** Builds the shareable link with the token in the fragment. */
export function publicTokenLink(path: string, token: string): string {
  return `${path}#t=${encodeURIComponent(token)}`;
}
