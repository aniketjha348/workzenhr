import type { MetadataRoute } from "next";
import { cacheLife } from "next/cache";
import { SITE_URL } from "@/config/app";

// Marketing surfaces only. Tenant/platform/auth paths are client-router
// views behind robots disallows (see robots.ts), and open job pages are
// tenant-scoped — they are intentionally not listed here.
// NOTE: must be async — 'use cache' functions must be async (build error).
export default async function sitemap(): Promise<MetadataRoute.Sitemap> {
  // Cache Components: `new Date()` here would silently de-prerender the
  // sitemap without 'use cache' (bundled prerender docs). 'max' keeps it
  // a static ○ route; lastModified changes only matter at deploy cadence.
  "use cache";
  cacheLife("max");
  const lastModified = new Date();
  return [
    {
      url: SITE_URL,
      lastModified,
      changeFrequency: "yearly",
      priority: 1,
    },
    {
      url: `${SITE_URL}/careers`,
      lastModified,
      changeFrequency: "monthly",
      priority: 0.7,
    },
    {
      url: `${SITE_URL}/demo`,
      lastModified,
      changeFrequency: "monthly",
      priority: 0.5,
    },
    {
      url: `${SITE_URL}/hrms-software`,
      lastModified,
      changeFrequency: "monthly",
      priority: 0.9,
    },
    {
      url: `${SITE_URL}/payroll-software-india`,
      lastModified,
      changeFrequency: "monthly",
      priority: 0.9,
    },
    {
      url: `${SITE_URL}/pricing`,
      lastModified,
      changeFrequency: "monthly",
      priority: 0.9,
    },
    {
      url: `${SITE_URL}/privacy`,
      lastModified,
      changeFrequency: "yearly",
      priority: 0.4,
    },
    {
      url: `${SITE_URL}/terms`,
      lastModified,
      changeFrequency: "yearly",
      priority: 0.4,
    },
    {
      url: `${SITE_URL}/security`,
      lastModified,
      changeFrequency: "yearly",
      priority: 0.4,
    },
    {
      url: `${SITE_URL}/dpa`,
      lastModified,
      changeFrequency: "yearly",
      priority: 0.4,
    },
  ];
}
