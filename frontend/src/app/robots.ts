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
  "/features",
  "/product",
  "/faq",
  "/resources",
  "/solutions",
];

// Public landing pages and the dedicated /guides editorial section are
// crawlable. /resources remains the SPA FAQ anchor and stays disallowed.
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
        allow: PUBLIC_ALLOW_PATHS,
        disallow: PRIVATE_AND_SPA_PATHS,
      },
    ],
    sitemap: `${SITE_URL}/sitemap.xml`,
    host: SITE_URL,
  };
}
