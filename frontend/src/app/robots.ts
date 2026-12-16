import type { MetadataRoute } from "next";
import { SITE_URL } from "@/config/app";

// Replaces the former static public/robots.txt so the Sitemap/host
// directives track SITE_URL. Auth and app surfaces are client-router
// views served by the catch-all — keep crawlers out of them (they
// would otherwise index unlimited soft-404 duplicates at root metadata).
// AI search crawlers are explicitly welcomed (GEO): the marketing
// content they need is in the server-rendered page + llms.txt.
export default function robots(): MetadataRoute.Robots {
  return {
    rules: [
      {
        userAgent: "*",
        allow: "/",
        disallow: ["/api/", "/admin", "/app", "/login", "/signup"],
      },
      {
        userAgent: [
          "GPTBot",
          "OAI-SearchBot",
          "ChatGPT-User",
          "ClaudeBot",
          "PerplexityBot",
          "Google-Extended",
          "Applebot-Extended",
        ],
        allow: "/",
      },
    ],
    sitemap: `${SITE_URL}/sitemap.xml`,
    host: SITE_URL,
  };
}
