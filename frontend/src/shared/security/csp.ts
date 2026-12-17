// WorkZen HR — per-request Content-Security-Policy (#23).
//
// script-src is nonce-based with 'strict-dynamic': every response gets a
// fresh nonce from proxy.ts, Next.js applies it to its own bootstrap and page
// chunks, and only scripts loaded by those trusted scripts may execute. This
// removes 'unsafe-inline' from script-src, so an injected inline script can no
// longer run even if an XSS bug reaches the React tree.
//
// style-src keeps 'unsafe-inline': style attributes and the inline <style>
// tags Next.js emits for route CSS are not covered by the script nonce and
// style injection alone cannot execute script under this policy.
//
// connect-src is 'self' only: nothing in the app talks to Cloudflare
// Insights (the old policy whitelisted static/cloudflareinsights.com for a
// script that is not loaded anywhere); the production edge is AWS ALB + ACM.

export interface CspOptions {
  isDev?: boolean;
}

/** Fresh 128-bit base64 nonce, valid for the CSP grammar. */
export function createNonce(): string {
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary);
}

export function buildCsp(nonce: string, { isDev = false }: CspOptions = {}): string {
  const scriptSrc = ["'self'", `'nonce-${nonce}'`, "'strict-dynamic'"];
  // React/Turbopack debugging needs eval in development only.
  if (isDev) scriptSrc.push("'unsafe-eval'");
  const directives = [
    "default-src 'self'",
    `script-src ${scriptSrc.join(" ")}`,
    "style-src 'self' 'unsafe-inline'",
    "img-src 'self' data: blob:",
    "font-src 'self' data:",
    "connect-src 'self'",
    "object-src 'none'",
    "frame-ancestors 'none'",
    "base-uri 'self'",
    "form-action 'self'",
  ];
  if (!isDev) directives.push("upgrade-insecure-requests");
  return directives.join("; ");
}

/** The nonce embedded in a CSP header (for tests/assertions). */
export function nonceFromCsp(csp: string): string | null {
  const match = /'nonce-([A-Za-z0-9+/_-]+={0,2})'/.exec(csp);
  return match ? match[1] : null;
}
