import { afterEach, beforeEach, describe, expect, test } from "bun:test";

import { requestInsight, type InsightRequest } from "@/lib/ai/neon-gateway";
import { parseInsightJson } from "@/lib/ai/parse-insight";

// Task D3 (brief, ledger P12): server-only Neon AI gateway client.
// OpenAI-compatible POST {baseUrl}/chat/completions, Bearer auth,
// stream:false for v1. Missing key/baseUrl -> {status:"unavailable"}
// WITHOUT calling fetch; transport/parse failures -> {status:"error"};
// only programmer errors (empty prompt) throw TypeError.
// parseInsightJson is the tolerant extractor D4 consumes.

const REQ: InsightRequest = { system: "system prompt", user: "user prompt" };
const KEY = "test-api-key";
const BASE = "https://gateway.example/v1";

interface CapturedCall {
  url: string;
  init: RequestInit;
}

function mockFetch(handler: (call: CapturedCall) => Promise<Response> | Response) {
  const calls: CapturedCall[] = [];
  const fetchFn = (async (input: unknown, init?: RequestInit) => {
    const call: CapturedCall = { url: String(input), init: init ?? {} };
    calls.push(call);
    return handler(call);
  }) as unknown as typeof fetch;
  return { fetchFn, calls };
}

function okJson(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function chatBody(content: unknown, extra: Record<string, unknown> = {}) {
  return {
    model: "model-from-response",
    choices: [{ message: { role: "assistant", content } }],
    usage: { prompt_tokens: 11, completion_tokens: 7, total_tokens: 18 },
    ...extra,
  };
}

async function catchError(promise: Promise<unknown>): Promise<unknown> {
  try {
    await promise;
    return null;
  } catch (err) {
    return err;
  }
}

describe("requestInsight — ok path", () => {
  test("posts OpenAI-compatible chat completion and returns ok text/model/usage", async () => {
    const { fetchFn, calls } = mockFetch(async () => okJson(chatBody("  {\"summary\":\"ok\"}  ")));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: `${BASE}/` });

    expect(result.status).toBe("ok");
    if (result.status !== "ok") throw new Error("expected ok");
    expect(result.text).toBe('  {"summary":"ok"}  ');
    expect(result.model).toBe("model-from-response");
    expect(result.usage).toEqual({ promptTokens: 11, completionTokens: 7, totalTokens: 18 });

    expect(calls.length).toBe(1);
    expect(calls[0].url).toBe(`${BASE}/chat/completions`);
    expect(calls[0].init.method).toBe("POST");
    const headers = calls[0].init.headers as Record<string, string>;
    expect(headers.Authorization).toBe(`Bearer ${KEY}`);
    expect(headers["Content-Type"]).toContain("application/json");
    const body = JSON.parse(String(calls[0].init.body)) as Record<string, unknown>;
    expect(body.stream).toBe(false);
    expect(body.model).toBe("gpt-4o-mini");
    expect(body.messages).toEqual([
      { role: "system", content: "system prompt" },
      { role: "user", content: "user prompt" },
    ]);
    // Timeout plumbing: an AbortSignal must be wired into every request.
    expect(calls[0].init.signal).toBeInstanceOf(AbortSignal);
  });

  test("req.model overrides the default and is the fallback reported model", async () => {
    const body = chatBody("hello");
    delete (body as Record<string, unknown>).model;
    const { fetchFn, calls } = mockFetch(async () => okJson(body));

    const result = await requestInsight(
      { ...REQ, model: "claude-test" },
      { fetch: fetchFn, apiKey: KEY, baseUrl: BASE },
    );

    expect(result.status).toBe("ok");
    if (result.status !== "ok") throw new Error("expected ok");
    expect(result.model).toBe("claude-test");
    const sent = JSON.parse(String(calls[0].init.body)) as Record<string, unknown>;
    expect(sent.model).toBe("claude-test");
  });

  test("falls back to NEON_AI_* env vars when deps omit key/baseUrl", async () => {
    process.env.NEON_AI_API_KEY = KEY;
    process.env.NEON_AI_BASE_URL = BASE;
    const { fetchFn, calls } = mockFetch(async () => okJson(chatBody("from env")));

    const result = await requestInsight(REQ, { fetch: fetchFn });

    expect(result.status).toBe("ok");
    expect(calls[0].url).toBe(`${BASE}/chat/completions`);
    expect((calls[0].init.headers as Record<string, string>).Authorization).toBe(`Bearer ${KEY}`);
  });

  test("omits usage entirely when the response carries none", async () => {
    const body = chatBody("no usage");
    delete (body as Record<string, unknown>).usage;
    const { fetchFn } = mockFetch(async () => okJson(body));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("ok");
    if (result.status !== "ok") throw new Error("expected ok");
    expect(result.usage).toBeUndefined();
  });
});

// Env isolation: the unavailable-without-config cases must not leak
// NEON_AI_* values from the developer machine or a previous test.
const savedEnv: Record<string, string | undefined> = {};
beforeEach(() => {
  for (const name of ["NEON_AI_API_KEY", "NEON_AI_BASE_URL", "NEON_AI_MODEL"]) {
    savedEnv[name] = process.env[name];
    delete process.env[name];
  }
});
afterEach(() => {
  for (const name of Object.keys(savedEnv)) {
    if (savedEnv[name] === undefined) delete process.env[name];
    else process.env[name] = savedEnv[name];
  }
});

describe("requestInsight — unavailable without config (fetch never called)", () => {
  test("missing apiKey -> unavailable, no fetch", async () => {
    const { fetchFn, calls } = mockFetch(async () => okJson(chatBody("x")));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: "", baseUrl: BASE });

    expect(result.status).toBe("unavailable");
    if (result.status !== "unavailable") throw new Error("expected unavailable");
    expect(result.reason).toMatch(/not configured/i);
    expect(calls.length).toBe(0);
  });

  test("missing baseUrl -> unavailable, no fetch", async () => {
    const { fetchFn, calls } = mockFetch(async () => okJson(chatBody("x")));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: "   " });

    expect(result.status).toBe("unavailable");
    expect(calls.length).toBe(0);
  });

  test("no deps and no env -> unavailable, no fetch", async () => {
    const { fetchFn, calls } = mockFetch(async () => okJson(chatBody("x")));

    const result = await requestInsight(REQ, { fetch: fetchFn });

    expect(result.status).toBe("unavailable");
    expect(calls.length).toBe(0);
  });
});

describe("requestInsight — error results (never throws)", () => {
  test("HTTP error status -> error result naming the status", async () => {
    const { fetchFn } = mockFetch(async () => new Response("nope", { status: 500 }));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("error");
    if (result.status !== "error") throw new Error("expected error");
    expect(result.reason).toContain("500");
  });

  test("fetch rejects (network) -> error result", async () => {
    const { fetchFn } = mockFetch(async () => {
      throw new Error("socket hang up");
    });

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("error");
    if (result.status !== "error") throw new Error("expected error");
    expect(result.reason).toMatch(/failed/i);
  });

  test("timeout-shaped rejection -> error result mentioning the timeout", async () => {
    const { fetchFn } = mockFetch(async () => {
      const err = new Error("The operation timed out");
      err.name = "TimeoutError";
      throw err;
    });

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("error");
    if (result.status !== "error") throw new Error("expected error");
    expect(result.reason).toMatch(/timed out/i);
  });

  test("abort-shaped rejection -> error result mentioning the timeout", async () => {
    const { fetchFn } = mockFetch(async () => {
      const err = new Error("aborted");
      err.name = "AbortError";
      throw err;
    });

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("error");
    if (result.status !== "error") throw new Error("expected error");
    expect(result.reason).toMatch(/timed out/i);
  });

  test("non-JSON response body -> error result", async () => {
    const { fetchFn } = mockFetch(async () => new Response("<html>oops</html>", { status: 200 }));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("error");
  });

  test("malformed chat shape (no choices) -> error result", async () => {
    const { fetchFn } = mockFetch(async () => okJson({ model: "m", choices: [] }));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("error");
  });

  test("empty/blank message content -> error result", async () => {
    const { fetchFn } = mockFetch(async () => okJson(chatBody("   ")));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("error");
  });

  test("non-string message content -> error result", async () => {
    const { fetchFn } = mockFetch(async () => okJson(chatBody(42)));

    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });

    expect(result.status).toBe("error");
  });
});

describe("requestInsight — programmer errors throw TypeError", () => {
  const deps = {
    fetch: (async () => okJson(chatBody("x"))) as unknown as typeof fetch,
    apiKey: KEY,
    baseUrl: BASE,
  };

  test("empty system prompt throws TypeError", async () => {
    const err = await catchError(requestInsight({ system: "  ", user: "u" }, deps));
    expect(err).toBeInstanceOf(TypeError);
    expect((err as Error).message).toMatch(/system/);
  });

  test("empty user prompt throws TypeError", async () => {
    const err = await catchError(requestInsight({ system: "s", user: "" }, deps));
    expect(err).toBeInstanceOf(TypeError);
    expect((err as Error).message).toMatch(/user/);
  });

  test("non-object request throws TypeError", async () => {
    const err = await catchError(requestInsight(null as unknown as InsightRequest, deps));
    expect(err).toBeInstanceOf(TypeError);
  });

  test("blank model throws TypeError", async () => {
    const err = await catchError(requestInsight({ ...REQ, model: " " }, deps));
    expect(err).toBeInstanceOf(TypeError);
    expect((err as Error).message).toMatch(/model/);
  });
});

describe("requestInsight — browser-context boundary guard (fix round 1, I1)", () => {
  test("throws TypeError (boundary violation) when window === globalThis, without calling fetch", async () => {
    const { fetchFn, calls } = mockFetch(async () => okJson(chatBody("x")));
    const globals = globalThis as unknown as Record<string, unknown>;
    const originalWindow = globals.window;
    // Simulate a real browser global: window IS the global object.
    globals.window = globalThis;
    try {
      const err = await catchError(
        requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE }),
      );
      expect(err).toBeInstanceOf(TypeError);
      expect((err as Error).message).toMatch(/server-only/i);
      expect((err as Error).message).toMatch(/browser/i);
      expect(calls.length).toBe(0);
    } finally {
      globals.window = originalWindow;
    }
  });

  test("import guard predicate: module imported fine under happy-dom (separate window) and calls work there", async () => {
    // The static import at the top of this file executed under the
    // happy-dom preload, where `window` is a separate object and
    // `window !== globalThis` — the module-level guard therefore did
    // not fire. Pin that harness fact: the EXEMPTION is what makes
    // mocked-fetch tests importable, while a real browser global
    // (window === globalThis, previous test) trips both guards.
    const globals = globalThis as unknown as Record<string, unknown>;
    expect(globals.window).not.toBe(globalThis);
    const { fetchFn } = mockFetch(async () => okJson(chatBody("after restore")));
    const result = await requestInsight(REQ, { fetch: fetchFn, apiKey: KEY, baseUrl: BASE });
    expect(result.status).toBe("ok");
  });
});

describe("parseInsightJson — tolerant extractor", () => {
  test("parses a plain anomaly payload verbatim (typed fields only)", () => {
    const parsed = parseInsightJson(
      JSON.stringify({
        anomalies: [
          { metric: "Headcount", value: 247, expected: 240, severity: "high", description: "Spike" },
        ],
        summary: "Headcount spiked",
        confidence: 0.9,
      }),
    );
    expect(parsed).not.toBeNull();
    expect(parsed?.summary).toBe("Headcount spiked");
    expect(parsed?.confidence).toBe(0.9);
    expect(parsed?.anomalies).toEqual([
      { metric: "Headcount", value: 247, expected: 240, severity: "high", description: "Spike" },
    ]);
  });

  test("strips ```json code fences", () => {
    const parsed = parseInsightJson('```json\n{"summary":"fenced","confidence":0.5}\n```');
    expect(parsed?.summary).toBe("fenced");
    expect(parsed?.confidence).toBe(0.5);
  });

  test("strips bare ``` code fences", () => {
    const parsed = parseInsightJson('```\n{"summary":"bare","confidence":0.5}\n```');
    expect(parsed?.summary).toBe("bare");
  });

  test("extracts the JSON object from surrounding prose", () => {
    const parsed = parseInsightJson('Here you go: {"summary":"prose","confidence":0.7} hope that helps');
    expect(parsed?.summary).toBe("prose");
  });

  test("returns null for non-JSON, empty, non-string, array and empty-object inputs", () => {
    expect(parseInsightJson("not json at all")).toBeNull();
    expect(parseInsightJson("")).toBeNull();
    expect(parseInsightJson("   ")).toBeNull();
    expect(parseInsightJson(null)).toBeNull();
    expect(parseInsightJson(42)).toBeNull();
    expect(parseInsightJson("[1,2,3]")).toBeNull();
    expect(parseInsightJson("{}")).toBeNull();
    expect(parseInsightJson('{"unknownField":123}')).toBeNull();
  });

  test("drops unknown fields and wrongly-typed fields instead of passing them through", () => {
    const parsed = parseInsightJson(
      JSON.stringify({
        summary: "kept",
        confidence: "high",
        predicted: "soon",
        hacker: "<script>alert(1)</script>",
      }),
    );
    expect(parsed?.summary).toBe("kept");
    expect(parsed?.confidence).toBeUndefined();
    expect(parsed?.predicted).toBeUndefined();
    expect("hacker" in (parsed ?? {})).toBe(false);
  });

  test("drops non-finite numbers (1e999 parses to Infinity)", () => {
    const parsed = parseInsightJson('{"predicted":1e999,"summary":"s","confidence":0.4}');
    expect(parsed?.predicted).toBeUndefined();
    expect(parsed?.confidence).toBe(0.4);
  });

  test("keeps a finite out-of-range confidence for the panel to judge (no clamping)", () => {
    expect(parseInsightJson('{"summary":"s","confidence":1.5}')?.confidence).toBe(1.5);
    expect(parseInsightJson('{"summary":"s","confidence":-0.2}')?.confidence).toBe(-0.2);
  });

  test("filters anomaly/action items that are not usable objects", () => {
    const parsed = parseInsightJson(
      JSON.stringify({
        anomalies: [
          "nope",
          42,
          null,
          {},
          { description: "real anomaly" },
          { metric: "OnlyMetric" },
          { value: 3 },
        ],
        actions: ["nope", {}, { title: "Do thing", url: "https://example.com" }],
        factors: ["kept", 7, null, "also kept"],
        confidence: 0.8,
      }),
    );
    expect(parsed?.anomalies).toEqual([
      { description: "real anomaly" },
      { metric: "OnlyMetric" },
    ]);
    expect(parsed?.actions).toEqual([{ title: "Do thing", url: "https://example.com" }]);
    expect(parsed?.factors).toEqual(["kept", "also kept"]);
  });

  test("parses the forecast and benchmark shapes", () => {
    const forecast = parseInsightJson(
      '{"predicted":250,"confidence":0.6,"factors":["hiring"],"recommendation":"plan"}',
    );
    expect(forecast).toEqual({
      predicted: 250,
      confidence: 0.6,
      factors: ["hiring"],
      recommendation: "plan",
    });
    const benchmark = parseInsightJson(
      '{"tenantValue":10,"benchmarkValue":12,"percentile":40,"gap":-2,"recommendation":"close gap","confidence":0.7}',
    );
    expect(benchmark?.tenantValue).toBe(10);
    expect(benchmark?.gap).toBe(-2);
    expect(benchmark?.recommendation).toBe("close gap");
  });
});
