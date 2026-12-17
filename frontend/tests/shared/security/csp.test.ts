import { describe, expect, test } from "bun:test";
import { buildCsp, createNonce, nonceFromCsp } from "@/shared/security/csp";

describe("CSP builder (#23)", () => {
  test("script-src is nonce + strict-dynamic, never unsafe-inline", () => {
    const nonce = createNonce();
    const csp = buildCsp(nonce);
    const scriptSrc = csp.split("; ").find((d) => d.startsWith("script-src"));
    expect(scriptSrc).toBe(`script-src 'self' 'nonce-${nonce}' 'strict-dynamic'`);
    expect(scriptSrc).not.toContain("unsafe-inline");
    expect(csp).not.toContain("unsafe-eval");
    expect(nonceFromCsp(csp)).toBe(nonce);
  });

  test("nonces are random per call and base64-safe", () => {
    const a = createNonce();
    const b = createNonce();
    expect(a).not.toBe(b);
    expect(a).toMatch(/^[A-Za-z0-9+/]+={0,2}$/);
    expect(a.length).toBeGreaterThanOrEqual(20);
  });

  test("development adds unsafe-eval but still no unsafe-inline script", () => {
    const csp = buildCsp(createNonce(), { isDev: true });
    expect(csp).toContain("'unsafe-eval'");
    expect(csp).not.toContain("upgrade-insecure-requests");
    expect(csp.split("; ").find((d) => d.startsWith("script-src"))).not.toContain("unsafe-inline");
  });

  test("no third-party origins remain (Cloudflare Insights unused) and hardening directives hold", () => {
    const csp = buildCsp(createNonce());
    expect(csp).not.toContain("cloudflareinsights");
    expect(csp).toContain("connect-src 'self'");
    expect(csp).toContain("frame-ancestors 'none'");
    expect(csp).toContain("base-uri 'self'");
    expect(csp).toContain("form-action 'self'");
    expect(csp).toContain("object-src 'none'");
    expect(csp).toContain("style-src 'self' 'unsafe-inline'");
  });
});
