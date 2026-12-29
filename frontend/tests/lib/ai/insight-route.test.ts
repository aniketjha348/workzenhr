import { describe, expect, test } from "bun:test";

import {
  MAX_BODY_BYTES,
  MAX_SYSTEM_CHARS,
  MAX_USER_CHARS,
  createFixedWindowLimiter,
  handleInsightRequest,
  resolveBackendOrigin,
  type InsightRouteDeps,
} from "@/lib/ai/insight-route";
import type { InsightRequest, InsightResult } from "@/lib/ai/neon-gateway";
import { POST } from "@/app/ai/insights/route";

// POST /ai/insights: outside /api/* (ALB/rewrite shadowing), auth-gated via
// backend /api/v1/auth/me using the forwarded session cookie, rate limited
// per session, and emitting only the typed {status, reason} contract.

const SESSION_COOKIE = "workzenhr_session=session-token-abc";
const ORIGIN = "https://api.example";

const TENANT_ME = {
  success: true,
  data: {
    userType: "tenant",
    tenant: {
      userType: "tenant",
      user: { id: "u1", email: "hr@acme.test" },
      tenant: { id: "t1", slug: "acme" },
      permissions: [],
      planModules: [],
    },
    platform: null,
  },
};

const PLATFORM_ME = {
  success: true,
  data: {
    userType: "platform",
    tenant: null,
    platform: {
      userType: "platform",
      user: { id: "p1", email: "ops@workzenhr.in" },
    },
  },
};

const NONE_ME = {
  success: true,
  data: { userType: "none", tenant: null, platform: null },
};

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function makeSessionFetch(status: number, body: unknown) {
  const calls: { url: string; init: RequestInit }[] = [];
  const fetchFn = (async (input: unknown, init?: RequestInit) => {
    calls.push({ url: String(input), init: init ?? {} });
    return jsonResponse(body, status);
  }) as unknown as typeof fetch;
  return { fetchFn, calls };
}

function insightRequest(options: {
  cookie?: string | null;
  body?: unknown;
  rawBody?: string;
} = {}): Request {
  const headers = new Headers({ "content-type": "application/json" });
  const cookie = options.cookie === undefined ? SESSION_COOKIE : options.cookie;
  if (cookie !== null) headers.set("cookie", cookie);
  return new Request("https://acme.workzenhr.in/ai/insights", {
    method: "POST",
    headers,
    body: options.rawBody ?? JSON.stringify(options.body ?? { system: "system prompt", user: "user prompt" }),
  });
}

function makeGateway(result: InsightResult | (() => Promise<InsightResult>)) {
  const calls: InsightRequest[] = [];
  const fn = (async (req: InsightRequest) => {
    calls.push(req);
    return typeof result === "function" ? result() : result;
  }) as (req: InsightRequest) => Promise<InsightResult>;
  return { fn, calls };
}

function baseDeps(overrides: Partial<InsightRouteDeps> = {}): InsightRouteDeps {
  return {
    backendOrigin: ORIGIN,
    limiter: createFixedWindowLimiter({ limit: 1000, windowMs: 60_000 }),
    ...overrides,
  };
}

describe("resolveBackendOrigin", () => {
  test("uses BACKEND_URL when configured and strips trailing slashes", () => {
    expect(resolveBackendOrigin({ BACKEND_URL: "  https://api.internal:8443///  " })).toBe(
      "https://api.internal:8443",
    );
  });

  test("falls back to the public API host in production", () => {
    expect(resolveBackendOrigin({ NODE_ENV: "production" })).toBe("https://api.workzenhr.in");
  });

  test("falls back to the local backend outside production", () => {
    expect(resolveBackendOrigin({ NODE_ENV: "production", BACKEND_URL: "" })).toBe(
      "https://api.workzenhr.in",
    );
    expect(resolveBackendOrigin({})).toBe("http://localhost:8080");
    expect(resolveBackendOrigin({ NODE_ENV: "development" })).toBe("http://localhost:8080");
  });

  test("rejects invalid or non-HTTP(S) origins", () => {
    expect(resolveBackendOrigin({ BACKEND_URL: "ftp://api.internal" })).toBeNull();
    expect(resolveBackendOrigin({ BACKEND_URL: "not a url" })).toBeNull();
  });
});

describe("createFixedWindowLimiter", () => {
  test("blocks after the limit and reports Retry-After seconds", () => {
    let now = 10_000;
    const limiter = createFixedWindowLimiter({ limit: 2, windowMs: 60_000, now: () => now });
    expect(limiter.consume("key-a").allowed).toBe(true);
    expect(limiter.consume("key-a").allowed).toBe(true);
    const blocked = limiter.consume("key-a");
    expect(blocked.allowed).toBe(false);
    expect(blocked.retryAfterSeconds).toBe(60);
    // Another session is unaffected.
    expect(limiter.consume("key-b").allowed).toBe(true);

    now += 30_000;
    const stillBlocked = limiter.consume("key-a");
    expect(stillBlocked.allowed).toBe(false);
    expect(stillBlocked.retryAfterSeconds).toBe(30);

    now += 30_000;
    expect(limiter.consume("key-a").allowed).toBe(true);
  });
});

describe("handleInsightRequest auth gate", () => {
  test("rejects a request without any Cookie header before calling the backend", async () => {
    const { fetchFn, calls } = makeSessionFetch(200, TENANT_ME);
    const gateway = makeGateway({ status: "ok", text: "model answer", model: "m" });
    const response = await handleInsightRequest(
      insightRequest({ cookie: null }),
      baseDeps({ fetch: fetchFn, requestInsight: gateway.fn }),
    );
    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({
      status: "error",
      reason: "Sign in to use AI insights.",
    });
    expect(calls.length).toBe(0);
    expect(gateway.calls.length).toBe(0);
  });

  test.each([
    "workzenhr_csrf=only-csrf",
    "workzenhr_session=",
    "workzenhr_session=   ; workzenhr_csrf=x",
  ])("rejects a cookie header without a session token: %s", async (cookie) => {
    const { fetchFn, calls } = makeSessionFetch(200, TENANT_ME);
    const gateway = makeGateway({ status: "ok", text: "model answer", model: "m" });
    const response = await handleInsightRequest(
      insightRequest({ cookie }),
      baseDeps({ fetch: fetchFn, requestInsight: gateway.fn }),
    );
    expect(response.status).toBe(401);
    expect(calls.length).toBe(0);
    expect(gateway.calls.length).toBe(0);
  });

  test("verifies the session against backend /api/v1/auth/me with the forwarded cookie", async () => {
    const { fetchFn, calls } = makeSessionFetch(200, TENANT_ME);
    const gateway = makeGateway({ status: "ok", text: "Attendance looks stable.", model: "gpt-4o-mini" });
    const response = await handleInsightRequest(
      insightRequest({ body: { system: "  sys prompt  ", user: "  usr prompt  " } }),
      baseDeps({ fetch: fetchFn, requestInsight: gateway.fn }),
    );

    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(await response.json()).toEqual({
      status: "ok",
      text: "Attendance looks stable.",
      model: "gpt-4o-mini",
    });

    expect(calls.length).toBe(1);
    expect(calls[0].url).toBe(`${ORIGIN}/api/v1/auth/me`);
    expect(calls[0].init.method).toBe("GET");
    expect(calls[0].init.cache).toBe("no-store");
    expect(calls[0].init.signal).toBeInstanceOf(AbortSignal);
    const headers = calls[0].init.headers as Record<string, string>;
    expect(headers.Cookie).toBe(SESSION_COOKIE);
    expect(headers.Accept).toBe("application/json");

    expect(gateway.calls).toEqual([{ system: "sys prompt", user: "usr prompt" }]);
  });

  test("treats userType none with HTTP 200 as unauthenticated (payload is authoritative)", async () => {
    const { fetchFn } = makeSessionFetch(200, NONE_ME);
    const gateway = makeGateway({ status: "ok", text: "never", model: "m" });
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({ fetch: fetchFn, requestInsight: gateway.fn }),
    );
    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({
      status: "error",
      reason: "Sign in to use AI insights.",
    });
    expect(gateway.calls.length).toBe(0);
  });

  test("rejects a tenant discriminator with a missing tenant block", async () => {
    const { fetchFn } = makeSessionFetch(200, {
      success: true,
      data: { userType: "tenant", tenant: null, platform: null },
    });
    const gateway = makeGateway({ status: "ok", text: "never", model: "m" });
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({ fetch: fetchFn, requestInsight: gateway.fn }),
    );
    expect(response.status).toBe(401);
    expect(gateway.calls.length).toBe(0);
  });

  test("accepts a valid platform session block", async () => {
    const { fetchFn } = makeSessionFetch(200, PLATFORM_ME);
    const gateway = makeGateway({ status: "unavailable", reason: "AI gateway not configured." });
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({ fetch: fetchFn, requestInsight: gateway.fn }),
    );
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({
      status: "unavailable",
      reason: "AI gateway not configured.",
    });
    expect(gateway.calls.length).toBe(1);
  });

  test("maps backend non-200 (non-auth) or malformed payload to 503 verification failure", async () => {
    for (const [status, body] of [
      [500, { success: false, error: "boom" }],
      [200, { success: false, data: null, error: "bad" }],
      [200, "not-an-envelope"],
    ] as const) {
      const { fetchFn } = makeSessionFetch(status, body);
      const gateway = makeGateway({ status: "ok", text: "never", model: "m" });
      const response = await handleInsightRequest(
        insightRequest(),
        baseDeps({ fetch: fetchFn, requestInsight: gateway.fn }),
      );
      expect(response.status).toBe(503);
      expect(await response.json()).toEqual({
        status: "error",
        reason: "Could not verify your session. Please try again.",
      });
      expect(gateway.calls.length).toBe(0);
    }
  });

  test("maps backend 401 to 401 unauthenticated", async () => {
    const { fetchFn } = makeSessionFetch(401, { success: false, error: "unauthorized" });
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({ fetch: fetchFn, requestInsight: makeGateway({ status: "ok", text: "x", model: "m" }).fn }),
    );
    expect(response.status).toBe(401);
  });

  test("maps a failing session fetch to 503 without throwing", async () => {
    const fetchFn = (async () => {
      throw new TypeError("connection refused");
    }) as unknown as typeof fetch;
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({ fetch: fetchFn, requestInsight: makeGateway({ status: "ok", text: "x", model: "m" }).fn }),
    );
    expect(response.status).toBe(503);
  });

  test("misconfigured backend origin fails closed with 503", async () => {
    const { fetchFn, calls } = makeSessionFetch(200, TENANT_ME);
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({ fetch: fetchFn, backendOrigin: null }),
    );
    expect(response.status).toBe(503);
    expect(calls.length).toBe(0);
  });
});

describe("handleInsightRequest body and gateway contract", () => {
  test("rejects invalid JSON body with a typed 400", async () => {
    const { fetchFn } = makeSessionFetch(200, TENANT_ME);
    const gateway = makeGateway({ status: "ok", text: "never", model: "m" });
    const response = await handleInsightRequest(
      insightRequest({ rawBody: "{not-json" }),
      baseDeps({ fetch: fetchFn, requestInsight: gateway.fn }),
    );
    expect(response.status).toBe(400);
    expect(await response.json()).toEqual({ status: "error", reason: "Invalid JSON body." });
    expect(gateway.calls.length).toBe(0);
  });

  test("rejects blank or missing prompts with a typed 400", async () => {
    const { fetchFn } = makeSessionFetch(200, TENANT_ME);
    const gateway = makeGateway({ status: "ok", text: "never", model: "m" });
    const deps = baseDeps({ fetch: fetchFn, requestInsight: gateway.fn });
    for (const body of [{ system: "", user: "u" }, { system: "s", user: "   " }, {}]) {
      const response = await handleInsightRequest(insightRequest({ body }), deps);
      expect(response.status).toBe(400);
      expect(await response.json()).toEqual({
        status: "error",
        reason: "`system` and `user` prompts are required.",
      });
    }
    expect(gateway.calls.length).toBe(0);
  });

  test("rejects oversized request bodies with 413 without calling the gateway", async () => {
    const { fetchFn } = makeSessionFetch(200, TENANT_ME);
    const gateway = makeGateway({ status: "ok", text: "never", model: "m" });
    const deps = baseDeps({ fetch: fetchFn, requestInsight: gateway.fn });
    const response = await handleInsightRequest(
      insightRequest({ body: { system: "s", user: "x".repeat(MAX_BODY_BYTES) } }),
      deps,
    );
    expect(response.status).toBe(413);
    expect(await response.json()).toEqual({
      status: "error",
      reason: "Request body is too large.",
    });
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(gateway.calls.length).toBe(0);
  });

  test("rejects oversized prompts over the size caps with a typed 400", async () => {
    const { fetchFn } = makeSessionFetch(200, TENANT_ME);
    const gateway = makeGateway({ status: "ok", text: "never", model: "m" });
    const deps = baseDeps({ fetch: fetchFn, requestInsight: gateway.fn });
    for (const body of [
      { system: "x".repeat(MAX_SYSTEM_CHARS + 1), user: "u" },
      { system: "s", user: "x".repeat(MAX_USER_CHARS + 1) },
    ]) {
      const response = await handleInsightRequest(insightRequest({ body }), deps);
      expect(response.status).toBe(400);
      expect(await response.json()).toEqual({ status: "error", reason: "Prompt is too long." });
    }
    expect(gateway.calls.length).toBe(0);
  });

  test("maps unavailable gateway result to 200 unavailable", async () => {
    const { fetchFn } = makeSessionFetch(200, TENANT_ME);
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({
        fetch: fetchFn,
        requestInsight: makeGateway({
          status: "unavailable",
          reason: "AI insights are not configured (missing NEON_AI_API_KEY or NEON_AI_BASE_URL).",
        }).fn,
      }),
    );
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({
      status: "unavailable",
      reason: "AI insights are not configured (missing NEON_AI_API_KEY or NEON_AI_BASE_URL).",
    });
  });

  test("maps gateway error result to 502 typed error", async () => {
    const { fetchFn } = makeSessionFetch(200, TENANT_ME);
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({
        fetch: fetchFn,
        requestInsight: makeGateway({ status: "error", reason: "AI request timed out. Please try again." }).fn,
      }),
    );
    expect(response.status).toBe(502);
    expect(await response.json()).toEqual({
      status: "error",
      reason: "AI request timed out. Please try again.",
    });
  });

  test("catches a throwing gateway and returns a safe 502", async () => {
    const { fetchFn } = makeSessionFetch(200, TENANT_ME);
    const response = await handleInsightRequest(
      insightRequest(),
      baseDeps({
        fetch: fetchFn,
        requestInsight: (async () => {
          throw new Error("secret upstream detail: sk-live-123");
        }) as () => Promise<InsightResult>,
      }),
    );
    expect(response.status).toBe(502);
    const payload = (await response.json()) as { status: string; reason: string };
    expect(payload).toEqual({ status: "error", reason: "AI request failed. Please try again." });
    expect(payload.reason).not.toContain("secret");
  });

  test("rate limits per session token before reaching the gateway", async () => {
    const { fetchFn } = makeSessionFetch(200, TENANT_ME);
    const gateway = makeGateway({ status: "ok", text: "model answer", model: "m" });
    const limiter = createFixedWindowLimiter({ limit: 2, windowMs: 60_000 });
    const deps = baseDeps({ fetch: fetchFn, requestInsight: gateway.fn, limiter });

    const first = await handleInsightRequest(insightRequest(), deps);
    const second = await handleInsightRequest(insightRequest(), deps);
    const third = await handleInsightRequest(insightRequest(), deps);

    expect(first.status).toBe(200);
    expect(second.status).toBe(200);
    expect(third.status).toBe(429);
    expect(third.headers.get("retry-after")).toBe("60");
    expect(await third.json()).toEqual({
      status: "error",
      reason: "Too many AI insight requests. Please wait a minute and try again.",
    });
    expect(gateway.calls.length).toBe(2);

    // A different session token has its own bucket.
    const otherCookie = "workzenhr_session=another-session-token";
    const other = await handleInsightRequest(insightRequest({ cookie: otherCookie }), deps);
    expect(other.status).toBe(200);
  });
});

describe("POST /ai/insights route export", () => {
  test("route handler rejects requests without a session cookie", async () => {
    const response = await POST(insightRequest({ cookie: null }));
    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({
      status: "error",
      reason: "Sign in to use AI insights.",
    });
  });
});
