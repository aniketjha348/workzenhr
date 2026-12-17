import { describe, expect, test } from "bun:test";
import { NextRequest } from "next/server";
import { proxy } from "../src/proxy";

// The proxy runs inside Next's standalone server, where request.nextUrl is
// built from the server's bind host (localhost) instead of the incoming Host
// header. These tests pin the Host-header routing contract so the marketing
// homepage cannot silently regress to the client SPA shell.
function run(host: string, path = "/") {
  const request = new NextRequest(`http://localhost:3000${path}`, {
    headers: { host },
  });
  return proxy(request);
}

describe("proxy host topology", () => {
  test.each(["workzenhr.in", "www.workzenhr.in", "workzenhr.in:443"])(
    "marketing host %s keeps the server-rendered homepage",
    (host) => {
      const response = run(host);
      expect(response.headers.get("x-middleware-next")).toBe("1");
      expect(response.headers.get("x-middleware-rewrite")).toBeNull();
    },
  );

  test.each([
    "acme.workzenhr.in",
    "platform.workzenhr.in",
    "localhost:3000",
    "127.0.0.1:3000",
  ])("app host %s rewrites to the internal /spa route", (host) => {
    const response = run(host);
    expect(response.headers.get("x-middleware-next")).toBeNull();
    const rewrite = response.headers.get("x-middleware-rewrite");
    expect(rewrite).not.toBeNull();
    expect(new URL(rewrite as string).pathname).toBe("/spa");
  });

  test("tenant rewrite preserves the query string", () => {
    const response = run("acme.workzenhr.in", "/?utm_source=test");
    const rewrite = response.headers.get("x-middleware-rewrite");
    expect(new URL(rewrite as string).search).toBe("?utm_source=test");
  });

  test("unknown public host fails closed to marketing", () => {
    const response = run("preview.example.net");
    expect(response.headers.get("x-middleware-next")).toBe("1");
  });
});
