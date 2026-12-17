import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import path from "node:path";

// Loads the real public/sw.js in a small fake ServiceWorkerGlobalScope so the
// shipped policy + handlers are what gets tested (#67).

interface FakeResponse {
  ok: boolean;
  headers: { get(name: string): string | null };
  body?: string;
  clone(): FakeResponse;
}

function makeResponse(body: string, init: { ok?: boolean; contentType?: string; cacheControl?: string } = {}): FakeResponse {
  const headers: Record<string, string> = {
    "content-type": init.contentType ?? "text/html",
    "cache-control": init.cacheControl ?? "public, max-age=0",
  };
  const response: FakeResponse = {
    ok: init.ok ?? true,
    headers: { get: (name) => headers[name.toLowerCase()] ?? null },
    body,
    clone: () => makeResponse(body, { ok: response.ok, contentType: headers["content-type"], cacheControl: headers["cache-control"] }),
  };
  return response;
}

function createSw() {
  const listeners: Record<string, ((event: unknown) => void)[]> = {};
  const store = new Map<string, Map<string, FakeResponse>>();
  const caches = {
    async open(name: string) {
      if (!store.has(name)) store.set(name, new Map());
      const entries = store.get(name)!;
      return {
        async match(request: { url?: string } | string) {
          const key = typeof request === "string" ? request : request.url!;
          const hit = entries.get(key);
          return hit ? hit.clone() : undefined;
        },
        async put(request: { url?: string } | string, response: FakeResponse) {
          const key = typeof request === "string" ? request : request.url!;
          entries.set(key, response);
        },
        async add(request: { url?: string } | string) {
          entries.set(typeof request === "string" ? request : request.url!, makeResponse("ok"));
        },
      };
    },
    async keys() {
      return [...store.keys()];
    },
    async delete(name: string) {
      return store.delete(name);
    },
  };

  const self: Record<string, unknown> = {
    location: { origin: "https://acme.workzenhr.in" },
    addEventListener(type: string, fn: (event: unknown) => void) {
      (listeners[type] ||= []).push(fn);
    },
    skipWaitingCalls: 0,
    skipWaiting() {
      self.skipWaitingCalls = (self.skipWaitingCalls as number) + 1;
    },
    clients: { async claim() {} },
  };

  const source = readFileSync(path.join(process.cwd(), "public", "sw.js"), "utf-8");
  new Function("self", "caches", "fetch", source)(self, caches, undefined);
  return { self, listeners, store };
}

function requestShape(url: string, method = "GET", mode: "navigate" | "cors" = "cors") {
  return { url, method, mode };
}

describe("service worker policy (#67)", () => {
  test("never treats API paths as cacheable static assets", () => {
    const { self } = createSw();
    const policy = self.__workzenSwPolicy as Record<string, (url: URL) => boolean>;
    expect(policy.isApiRequest(new URL("https://acme.workzenhr.in/api/v1/auth/me"))).toBe(true);
    expect(policy.isApiRequest(new URL("https://acme.workzenhr.in/api"))).toBe(true);
    expect(policy.isStaticPublicFile(new URL("https://acme.workzenhr.in/api/v1/payslips"))).toBe(false);
    expect(policy.isHashedAsset(new URL("https://acme.workzenhr.in/_next/static/chunks/main.js"))).toBe(true);
    expect(policy.isStaticPublicFile(new URL("https://acme.workzenhr.in/manifest.webmanifest"))).toBe(true);
    expect(policy.isStaticPublicFile(new URL("https://acme.workzenhr.in/app/ess"))).toBe(false);
  });

  test("only HTML responses without private/no-store headers are cached", () => {
    const { self } = createSw();
    const policy = self.__workzenSwPolicy as { isCacheableResponse: (r: FakeResponse) => boolean };
    expect(policy.isCacheableResponse(makeResponse("hi"))).toBe(true);
    expect(policy.isCacheableResponse(makeResponse("hi", { cacheControl: "private, no-store" }))).toBe(false);
    expect(policy.isCacheableResponse(makeResponse("err", { ok: false }))).toBe(false);
  });

  test("app shell paths are recognised (tenant root, /spa, /app/*, /admin/*)", () => {
    const { self } = createSw();
    const policy = self.__workzenSwPolicy as Record<string, (url: URL) => boolean>;
    for (const p of ["/", "/spa", "/app/ess", "/admin/tenants", "/login"]) {
      expect(policy.isAppShellPath(new URL(`https://acme.workzenhr.in${p}`))).toBe(true);
    }
    expect(policy.isAppShellPath(new URL("https://acme.workzenhr.in/pricing"))).toBe(false);
  });

  test("precache list contains only public static files, no API routes", () => {
    const { self } = createSw();
    const policy = self.__workzenSwPolicy as { PRECACHE: string[] };
    expect(policy.PRECACHE.length).toBeGreaterThan(0);
    for (const p of policy.PRECACHE) expect(p.startsWith("/api/")).toBe(false);
  });
});

function loadSw(options: { fetch?: (request: unknown) => Promise<FakeResponse> } = {}) {
  const source = readFileSync(path.join(process.cwd(), "public", "sw.js"), "utf-8");
  const store = new Map<string, Map<string, FakeResponse>>();
  const listeners: Record<string, ((event: unknown) => void)[]> = {};
  const self: Record<string, unknown> = {
    location: { origin: "https://acme.workzenhr.in" },
    addEventListener(type: string, fn: (event: unknown) => void) {
      (listeners[type] ||= []).push(fn);
    },
    skipWaitingCalls: 0,
    skipWaiting() {
      self.skipWaitingCalls = (self.skipWaitingCalls as number) + 1;
    },
    clients: { async claim() {} },
  };
  const cachesMock = {
    async open(name: string) {
      if (!store.has(name)) store.set(name, new Map());
      const entries = store.get(name)!;
      return {
        async match(request: string | { url?: string }) {
          const key = typeof request === "string" ? request : request.url!;
          return entries.get(key)?.clone();
        },
        async put(request: string | { url?: string }, response: FakeResponse) {
          const key = typeof request === "string" ? request : request.url!;
          entries.set(key, response);
        },
        async add(request: string | { url?: string }) {
          const key = typeof request === "string" ? request : request.url!;
          entries.set(key, makeResponse("ok"));
        },
      };
    },
    async keys() {
      return [...store.keys()];
    },
    async delete(name: string) {
      return store.delete(name);
    },
  };
  new Function("self", "caches", "fetch", source)(self, cachesMock, options.fetch);
  return { self, listeners, store };
}

describe("service worker handlers (#67)", () => {
  test("API fetch requests are left alone (no respondWith)", () => {
    const { listeners } = loadSw();
    let responded = false;
    listeners.fetch[0]({
      request: requestShape("https://acme.workzenhr.in/api/v1/auth/me"),
      respondWith: () => {
        responded = true;
      },
    });
    expect(responded).toBe(false);
  });

  test("mutations (POST punches / approvals) are never intercepted", () => {
    const { listeners } = loadSw();
    let responded = false;
    listeners.fetch[0]({
      request: requestShape("https://acme.workzenhr.in/api/v1/tenant/attendance/check-in", "POST"),
      respondWith: () => {
        responded = true;
      },
    });
    expect(responded).toBe(false);
  });

  test("static hashed assets are cached after the first successful fetch", async () => {
    let fetches = 0;
    const { listeners } = loadSw({
      fetch: async () => {
        fetches += 1;
        return makeResponse("console.log(1)", { contentType: "application/javascript" });
      },
    });
    const respond = (url: string) =>
      new Promise<FakeResponse>((resolve) => {
        listeners.fetch[0]({
          request: requestShape(url),
          respondWith: (p: Promise<FakeResponse>) => resolve(p),
        });
      });
    const url = "https://acme.workzenhr.in/_next/static/chunks/main.js";
    await respond(url);
    await respond(url);
    expect(fetches).toBe(1);
  });

  test("offline navigation falls back to the cached app shell", async () => {
    let online = true;
    const { listeners } = loadSw({
      fetch: async () => {
        if (!online) throw new Error("offline");
        return makeResponse("<html>shell</html>");
      },
    });
    const call = (url: string) =>
      new Promise<FakeResponse | undefined>((resolve) => {
        listeners.fetch[0]({
          request: requestShape(url, "GET", "navigate"),
          respondWith: (p: Promise<FakeResponse>) => resolve(p),
        });
      });

    await call("https://acme.workzenhr.in/app/ess");
    online = false;
    const offline = await call("https://acme.workzenhr.in/app/leave");
    expect(offline?.body).toBe("<html>shell</html>");
  });

  test("CLEAR_CACHES wipes only worker caches; SKIP_WAITING activates the new worker", async () => {
    const { self, listeners, store } = loadSw();
    store.set("wz-static-v1", new Map([["/icon-192.png", makeResponse("img")]]));
    store.set("wz-shell-v1", new Map([["/__app-shell", makeResponse("<html/>")]]));
    store.set("other-app-cache", new Map([["x", makeResponse("keep")]]));
    let cleared: Promise<void> | null = null;
    listeners.message[0]({ data: { type: "CLEAR_CACHES" }, waitUntil: (p: Promise<void>) => (cleared = p) });
    await cleared;
    expect(store.has("wz-static-v1")).toBe(false);
    expect(store.has("wz-shell-v1")).toBe(false);
    expect(store.has("other-app-cache")).toBe(true);

    listeners.message[0]({ data: { type: "SKIP_WAITING" } });
    expect(self.skipWaitingCalls).toBe(1);
  });
});
