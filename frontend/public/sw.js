/* WorkZen HR — service worker (#67).
 *
 * Scope (deliberate, privacy first):
 *   - Caches ONLY same-origin static app resources: hashed /_next/static
 *     build assets and public icons/manifest/fonts, plus the client app shell
 *     HTML (network-first; the shell renders no user data — all session data
 *     is fetched client-side from /api).
 *   - NEVER caches /api responses or any cross-origin request: employee,
 *     payroll, bank, tax and identity payloads stay out of every offline
 *     cache by default.
 *   - Never intercepts non-GET requests and never queues mutations: an
 *     offline attendance punch, payroll action or approval goes straight to
 *     the network and fails loudly (the app marks it failed), so nothing is
 *     ever falsely reported as saved.
 *   - Push notifications are intentionally absent: Web Push needs
 *     server-side subscription management, consent and revocation first (see
 *     docs/PWA.md).
 *   - The page can clear all worker caches on logout / session expiry /
 *     tenant switch via postMessage({ type: "CLEAR_CACHES" }), which the
 *     app calls from clearClientCache().
 *
 * Policy helpers are exposed on self.__workzenSwPolicy so tests can exercise
 * this exact file (tests/shared/pwa/service-worker.test.ts).
 */
(function () {
  var VERSION = "v3";
  var CACHE_PREFIX = "wz-";
  var STATIC_CACHE = CACHE_PREFIX + "static-" + VERSION;
  var SHELL_CACHE = CACHE_PREFIX + "shell-" + VERSION;
  var SHELL_FALLBACK_KEY = "/__app-shell";
  var PRECACHE = [
    "/manifest.webmanifest",
    "/icon.svg",
    "/apple-icon.png",
    "/favicon.ico",
    "/icon-192.png",
    "/icon-512.png",
    "/maskable-512.png",
  ];

  function isApiRequest(url) {
    return url.pathname === "/api" || url.pathname.indexOf("/api/") === 0;
  }

  function isHashedAsset(url) {
    return url.pathname.indexOf("/_next/static/") === 0;
  }

  function isStaticPublicFile(url) {
    if (isApiRequest(url)) return false;
    return /\.(?:png|ico|svg|webmanifest|woff2?|css|js|txt)$/.test(url.pathname);
  }

  function isNavigationRequest(request) {
    return request.mode === "navigate";
  }

  function isCacheableResponse(response) {
    if (!response || !response.ok) return false;
    var cc = (response.headers && response.headers.get && response.headers.get("cache-control")) || "";
    return !/no-store|private/i.test(cc);
  }

  function isHtmlResponse(response) {
    var type = (response.headers && response.headers.get && response.headers.get("content-type")) || "";
    return type.indexOf("text/html") !== -1;
  }

  /** Paths whose HTML is the generic client app shell (no server-rendered user data). */
  function isAppShellPath(url) {
    var p = url.pathname;
    return (
      p === "/" ||
      p === "/spa" ||
      p === "/login" ||
      p === "/admin/login" ||
      p.indexOf("/app/") === 0 ||
      p.indexOf("/admin/") === 0
    );
  }

  function absoluteKey(key) {
    if (self.location && self.location.origin) {
      return new URL(key, self.location.origin).toString();
    }
    return key;
  }

  async function cacheFirst(request, cacheName) {
    var cache = await caches.open(cacheName);
    var cached = await cache.match(request);
    if (cached) return cached;
    var response = await fetch(request);
    if (isCacheableResponse(response)) {
      cache.put(request, response.clone()).catch(function () {});
    }
    return response;
  }

  async function networkFirstShell(request) {
    var cache = await caches.open(SHELL_CACHE);
    try {
      var response = await fetch(request);
      if (isCacheableResponse(response) && isHtmlResponse(response)) {
        var url = new URL(request.url);
        cache.put(request, response.clone()).catch(function () {});
        if (isAppShellPath(url)) {
          cache.put(absoluteKey(SHELL_FALLBACK_KEY), response.clone()).catch(function () {});
        }
      }
      return response;
    } catch (error) {
      var cached = await cache.match(request, { ignoreSearch: true });
      if (cached) return cached;
      var shell = await cache.match(absoluteKey(SHELL_FALLBACK_KEY));
      if (shell) return shell;
      throw error;
    }
  }

  self.__workzenSwPolicy = {
    VERSION: VERSION,
    CACHE_PREFIX: CACHE_PREFIX,
    STATIC_CACHE: STATIC_CACHE,
    SHELL_CACHE: SHELL_CACHE,
    SHELL_FALLBACK_KEY: SHELL_FALLBACK_KEY,
    PRECACHE: PRECACHE,
    isApiRequest: isApiRequest,
    isHashedAsset: isHashedAsset,
    isStaticPublicFile: isStaticPublicFile,
    isNavigationRequest: isNavigationRequest,
    isCacheableResponse: isCacheableResponse,
    isAppShellPath: isAppShellPath,
  };

  self.addEventListener("install", function (event) {
    event.waitUntil(
      caches.open(STATIC_CACHE).then(function (cache) {
        return Promise.allSettled(
          PRECACHE.map(function (path) {
            return cache.add(new Request(path, { cache: "reload" }));
          })
        );
      })
    );
  });

  self.addEventListener("activate", function (event) {
    event.waitUntil(
      (async function () {
        var keys = await caches.keys();
        await Promise.all(
          keys
            .filter(function (key) {
              return key.indexOf(CACHE_PREFIX) === 0 && key !== STATIC_CACHE && key !== SHELL_CACHE;
            })
            .map(function (key) {
              return caches.delete(key);
            })
        );
        if (self.clients && self.clients.claim) await self.clients.claim();
      })()
    );
  });

  self.addEventListener("message", function (event) {
    var data = event.data || {};
    if (data.type === "SKIP_WAITING") {
      self.skipWaiting();
      return;
    }
    if (data.type === "CLEAR_CACHES") {
      var clear = (async function () {
        var keys = await caches.keys();
        await Promise.all(
          keys
            .filter(function (key) {
              return key.indexOf(CACHE_PREFIX) === 0;
            })
            .map(function (key) {
              return caches.delete(key);
            })
        );
      })();
      if (event.waitUntil) event.waitUntil(clear);
      else clear.catch(function () {});
    }
  });

  self.addEventListener("fetch", function (event) {
    var request = event.request;
    // Mutations are never intercepted or queued — they go straight to the network.
    if (request.method !== "GET") return;
    var url = new URL(request.url);
    if (url.origin !== (self.location && self.location.origin)) return;
    // Sensitive API payloads are never cached.
    if (isApiRequest(url)) return;

    if (isNavigationRequest(request)) {
      event.respondWith(networkFirstShell(request));
      return;
    }
    if (isHashedAsset(url) || isStaticPublicFile(url)) {
      event.respondWith(cacheFirst(request, STATIC_CACHE));
    }
  });
})();
