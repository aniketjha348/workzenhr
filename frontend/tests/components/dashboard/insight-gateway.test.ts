import { afterEach, describe, expect, spyOn, test } from "bun:test";

import { serverInsightGateway } from "@/components/dashboard/widget-mount";
import type { InsightRequest } from "@/lib/ai/neon-gateway";

// serverInsightGateway is the browser-side seam to POST /ai/insights
// (deliberately outside /api/* so the ALB/rewrite proxy does not shadow it;
// the server route owns NEON_AI_API_KEY). Contract under test: never throw,
// map every response shape to the panel's InsightResult discriminant, and
// surface transport failures as { status: "error" } so the UI shows retry.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function mockFetch(response: () => Promise<Response>) {
  const calls: { url: string; method: string; body: string | null }[] = [];
  const spy = spyOn(globalThis, "fetch").mockImplementation((async (...args: unknown[]) => {
    const [input, init] = args as [Request | URL | string, RequestInit | undefined];
    calls.push({
      url: input instanceof Request ? input.url : String(input),
      method: init?.method ?? "GET",
      body: typeof init?.body === "string" ? init.body : null,
    });
    return response();
  }) as never);
  restores.push(() => spy.mockRestore());
  return { calls, spy };
}

const REQ: InsightRequest = { system: "sys", user: "usr" };

describe("serverInsightGateway", () => {
  test("posts the prompt pair same-origin and maps an ok response", async () => {
    const { calls } = mockFetch(() =>
      Promise.resolve(Response.json({ status: "ok", text: "Attendance looks stable.", model: "gpt-4o-mini" })),
    );
    const result = await serverInsightGateway(REQ);
    expect(result).toEqual({ status: "ok", text: "Attendance looks stable.", model: "gpt-4o-mini" });
    expect(calls.length).toBe(1);
    expect(calls[0].method).toBe("POST");
    expect(calls[0].url).toContain("/ai/insights");
    expect(calls[0].url).not.toContain("/api/v1/ai/insights");
    // Body was sent as init.body on the fetch call.
    expect(calls[0].body).not.toBeNull();
    const body = JSON.parse(String(calls[0].body));
    expect(body).toEqual({ system: "sys", user: "usr" });
  });

  test("maps unavailable without throwing (unconfigured gateway stays honest)", async () => {
    mockFetch(() => Promise.resolve(Response.json({ status: "unavailable", reason: "AI gateway not configured." })));
    const result = await serverInsightGateway(REQ);
    expect(result).toEqual({ status: "unavailable", reason: "AI gateway not configured." });
  });

  test("maps an error body to { status: error } with the server reason", async () => {
    mockFetch(() =>
      Promise.resolve(new Response(JSON.stringify({ status: "error", reason: "Upstream timed out." }), { status: 502 })),
    );
    const result = await serverInsightGateway(REQ);
    expect(result.status).toBe("error");
    expect((result as { reason: string }).reason).toBe("Upstream timed out.");
  });

  test("an ok status with empty text is treated as an error, never a blank answer", async () => {
    mockFetch(() => Promise.resolve(Response.json({ status: "ok", text: "   ", model: "m" })));
    const result = await serverInsightGateway(REQ);
    expect(result.status).toBe("error");
  });

  test("network failure surfaces as error, never throws", async () => {
    mockFetch(async () => {
      throw new TypeError("Failed to fetch");
    });
    const result = await serverInsightGateway(REQ);
    expect(result.status).toBe("error");
    expect((result as { reason: string }).reason).toMatch(/connection/i);
  });

  test("non-JSON body degrades to a safe error message", async () => {
    mockFetch(() => Promise.resolve(new Response("<html>gateway down</html>", { status: 502 })));
    const result = await serverInsightGateway(REQ);
    expect(result.status).toBe("error");
    expect((result as { reason: string }).reason).not.toContain("html");
  });

  test("a raw backend error envelope is never surfaced to the user", async () => {
    mockFetch(() =>
      Promise.resolve(
        new Response(
          JSON.stringify({
            success: false,
            data: null,
            error: "Resource not found.",
            errorCode: "NOT_FOUND",
          }),
          { status: 404, headers: { "Content-Type": "application/json" } },
        ),
      ),
    );
    const result = await serverInsightGateway(REQ);
    expect(result.status).toBe("error");
    expect((result as { reason: string }).reason).not.toContain("Resource not found");
    expect((result as { reason: string }).reason).toContain("Could not generate insight");
  });

  test("legacy { error } bodies on a 400 are ignored in favour of the generic message", async () => {
    mockFetch(() =>
      Promise.resolve(
        new Response(JSON.stringify({ error: "Internal backend detail" }), {
          status: 400,
          headers: { "Content-Type": "application/json" },
        }),
      ),
    );
    const result = await serverInsightGateway(REQ);
    expect(result.status).toBe("error");
    expect((result as { reason: string }).reason).not.toContain("Internal backend detail");
  });

  test("maps a typed 401 error response reason for the sign-in gate", async () => {
    mockFetch(() =>
      Promise.resolve(
        new Response(JSON.stringify({ status: "error", reason: "Sign in to use AI insights." }), {
          status: 401,
          headers: { "Content-Type": "application/json" },
        }),
      ),
    );
    const result = await serverInsightGateway(REQ);
    expect(result).toEqual({ status: "error", reason: "Sign in to use AI insights." });
  });
});
