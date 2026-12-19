import type { MetadataRoute } from "next";
import { SITE_URL } from "@/config/app";

// Only genuinely private/internal paths are disallowed. Publicly reachable
// SPA routes (/login, /signup, the legacy marketing anchors) serve the /spa
// shell with `robots: { index: false, follow: false }`. Google can read that
// noindex directive only when crawling is allowed, so blocking them here
// would make noindex ineffective and let the URL appear in search.
const PRIVATE_INTERNAL_PATHS = [
  "/api/",
  "/spa",
  "/admin",
  "/app",
];

// Public landing pages and the dedicated /guides editorial section are
// crawlable. Legacy marketing anchors stay crawlable so their noindex shell
// is visible to crawlers that honour the directive.
const PUBLIC_ALLOW_PATHS = [
  "/",
  "/hrms-software",
  "/payroll-software-india",
  "/pricing",
  "/free-hrms-software-india",
  "/biometric-attendance-software",
  "/employee-self-service-software",
  "/payroll-software-for-small-business-india",
  "/leave-management-software",
  "/hrms-for-small-business-india",
  "/guides",
];

export default function robots(): MetadataRoute.Robots {
  return {
    rules: [
      {
        userAgent: "*",
        allow: PUBLIC_ALLOW_PATHS,
        disallow: PRIVATE_INTERNAL_PATHS,
      },
      // Search and retrieval bots: allow public indexable content so WorkZen
      // can be discovered in search and answer engines.
      {
        userAgent: [
          "OAI-SearchBot",
          "ChatGPT-User",
          "Claude-SearchBot",
          "PerplexityBot",
          "Applebot",
        ],
        allow: PUBLIC_ALLOW_PATHS,
        disallow: PRIVATE_INTERNAL_PATHS,
      },
      // Model-training and extended-data bots: kept as a separate policy group
      // so their allow/deny decision can be changed independently of search.
      {
        userAgent: [
          "GPTBot",
          "ClaudeBot",
          "Google-Extended",
          "Applebot-Extended",
        ],
        allow: PUBLIC_ALLOW_PATHS,
        disallow: PRIVATE_INTERNAL_PATHS,
      },
    ],
    sitemap: `${SITE_URL}/sitemap.xml`,
    host: SITE_URL,
  };
}
