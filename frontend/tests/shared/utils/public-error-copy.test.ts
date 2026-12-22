import { describe, expect, test } from "bun:test";
import { ApiClientError } from "@/shared/middleware/client-api.client";
import { publicErrorMessage } from "@/shared/utils/public-error-copy";
import { publicFetch } from "@/shared/utils/public-fetch";

const apiError = (status: number, code: string, message: string) =>
  new ApiClientError(status, code, message);

describe("publicErrorMessage", () => {
  test("never echoes the backend message on 4xx answers", () => {
    const sensitive = "An application for this job with this email already exists.";
    for (const status of [400, 401, 403, 404, 409, 422]) {
      const copy = publicErrorMessage(apiError(status, "ANY", sensitive), "Try again.");
      expect(copy).toBe("Try again.");
      expect(copy).not.toContain("already exists");
    }
  });

  test("network, rate-limit, lockout and outage failures get fixed copy", () => {
    expect(publicErrorMessage(apiError(0, "NETWORK_ERROR", "Network error"), "fallback")).toBe(
      "We couldn't reach the server. Check your connection and try again.",
    );
    expect(publicErrorMessage(apiError(429, "RATE_LIMITED", "slow down"), "fallback")).toBe(
      "Too many attempts. Wait a few minutes and try again.",
    );
    expect(publicErrorMessage(apiError(423, "LOCKED", "locked"), "fallback")).toBe(
      "This is temporarily locked. Try again later.",
    );
    expect(publicErrorMessage(apiError(503, "INTERNAL_ERROR", "stack trace"), "fallback")).toBe(
      "The service is temporarily unavailable. Try again in a moment.",
    );
  });

  test("unknown failures use the caller fallback or a generic line", () => {
    expect(publicErrorMessage(new Error("boom"), "Could not send this form.")).toBe(
      "Could not send this form.",
    );
    expect(publicErrorMessage("boom")).toBe("Something went wrong. Please try again in a moment.");
  });
});

describe("publicFetch", () => {
  test("wraps a backend rejection in ApiClientError and keeps its text off the page", async () => {
    const originalFetch = globalThis.fetch;
    globalThis.fetch = (async () =>
      new Response(
        JSON.stringify({
          success: false,
          error: "An application for this job with this email already exists.",
          errorCode: "CONFLICT",
        }),
        { status: 409, headers: { "Content-Type": "application/json" } },
      )) as unknown as typeof fetch;
    try {
      let caught: unknown;
      try {
        await publicFetch("/api/v1/public/careers/apply", { method: "POST" });
      } catch (err) {
        caught = err;
      }
      expect(caught).toBeInstanceOf(ApiClientError);
      if (!(caught instanceof ApiClientError)) throw new Error("expected ApiClientError");
      expect(caught.status).toBe(409);
      expect(caught.code).toBe("CONFLICT");
      const copy = publicErrorMessage(caught, "We couldn't send this application.");
      expect(copy).toBe("We couldn't send this application.");
      expect(copy).not.toContain("already exists");
    } finally {
      globalThis.fetch = originalFetch;
    }
  });

  test("maps a rejected fetch to a network error", async () => {
    const originalFetch = globalThis.fetch;
    globalThis.fetch = (async () => {
      throw new TypeError("Failed to fetch");
    }) as unknown as typeof fetch;
    try {
      await expect(publicFetch("/api/v1/public/x")).rejects.toMatchObject({
        status: 0,
        code: "NETWORK_ERROR",
      });
    } finally {
      globalThis.fetch = originalFetch;
    }
  });

  test("returns the unwrapped data on success", async () => {
    const originalFetch = globalThis.fetch;
    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ success: true, data: { ok: true } }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      })) as unknown as typeof fetch;
    try {
      await expect(publicFetch<{ ok: boolean }>("/api/v1/public/x")).resolves.toEqual({ ok: true });
    } finally {
      globalThis.fetch = originalFetch;
    }
  });
});
