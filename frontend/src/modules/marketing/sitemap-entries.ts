import type { MetadataRoute } from "next";

type SitemapEntryDefinition = {
  path: string;
  changeFrequency: NonNullable<MetadataRoute.Sitemap[number]["changeFrequency"]>;
  priority: number;
};

// List only dedicated, server-rendered public documents. The legacy client
// router handles /demo and /careers via the root shell; listing those URLs
// would advertise duplicate SPA responses as independent pages.
export const SITEMAP_ENTRY_DEFINITIONS: SitemapEntryDefinition[] = [
  { path: "/", changeFrequency: "monthly", priority: 1 },
  { path: "/hrms-software", changeFrequency: "monthly", priority: 0.9 },
  { path: "/payroll-software-india", changeFrequency: "monthly", priority: 0.9 },
  { path: "/pricing", changeFrequency: "monthly", priority: 0.9 },
  { path: "/about", changeFrequency: "monthly", priority: 0.7 },
  { path: "/contact", changeFrequency: "monthly", priority: 0.6 },
  { path: "/evidence", changeFrequency: "monthly", priority: 0.7 },
  { path: "/privacy", changeFrequency: "yearly", priority: 0.3 },
  { path: "/terms", changeFrequency: "yearly", priority: 0.3 },
  { path: "/security", changeFrequency: "yearly", priority: 0.3 },
  { path: "/dpa", changeFrequency: "yearly", priority: 0.3 },
];

export function buildSitemapEntries(
  siteUrl: string,
  lastModified: Date = new Date(),
): MetadataRoute.Sitemap {
  return SITEMAP_ENTRY_DEFINITIONS.map(({ path, changeFrequency, priority }) => ({
    url: path === "/" ? siteUrl : `${siteUrl}${path}`,
    lastModified,
    changeFrequency,
    priority,
  }));
}
