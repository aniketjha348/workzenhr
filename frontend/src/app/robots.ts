import type { MetadataRoute } from "next";
import { SITE_URL } from "@/config/app";

// Public marketing pages are crawlable. The product, auth and legacy SPA
// routes resolve through the client-router rewrite and are not independent
// indexable documents, so keep them out of crawler discovery.
const PRIVATE_AND_SPA_PATHS = [
  "/api/",
  "/spa",
  "/admin",
  "/app",
  "/login",
  "/signup",
  "/demo",
  "/careers",
  "/privacy",
  "/terms",
  "/security",
  "/dpa",
  "/features",
  "/product",
  "/faq",
  "/resources",
];

export default function robots(): MetadataRoute.Robots {
  return {
    rules: [
      {
        userAgent: "*",
        allow: ["/", "/hrms-software", "/payroll-software-india", "/pricing"],
        disallow: PRIVATE_AND_SPA_PATHS,
      },
      // Specific user-agent groups must repeat disallows: once a crawler has
      // its own group, it must not rely on the wildcard group's restrictions.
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
        allow: ["/", "/hrms-software", "/payroll-software-india", "/pricing"],
        disallow: PRIVATE_AND_SPA_PATHS,
      },
    ],
    sitemap: `${SITE_URL}/sitemap.xml`,
    host: SITE_URL,
  };
}
