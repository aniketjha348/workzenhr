import type { MetadataRoute } from "next";
import { GUIDES } from "@/modules/marketing/content/guides";
import { LANDING_PAGES } from "@/modules/marketing/content/landing-pages";

type SitemapEntryDefinition = {
  path: string;
  changeFrequency: NonNullable<MetadataRoute.Sitemap[number]["changeFrequency"]>;
  priority: number;
};

// List only dedicated, server-rendered public documents. The legacy client
// router handles /demo and /careers via the root shell; listing those URLs
// would advertise duplicate SPA responses as independent pages. /resources is
// the SPA FAQ anchor and stays excluded; editorial content lives under /guides.
export const SITEMAP_ENTRY_DEFINITIONS: SitemapEntryDefinition[] = [
  { path: "/", changeFrequency: "monthly", priority: 1 },
  { path: "/hrms-software", changeFrequency: "monthly", priority: 0.9 },
  { path: "/payroll-software-india", changeFrequency: "monthly", priority: 0.9 },
  { path: "/pricing", changeFrequency: "monthly", priority: 0.9 },
  ...LANDING_PAGES.map((page) => ({
    path: `/${page.slug}`,
    changeFrequency: "monthly" as const,
    priority: 0.8,
  })),
  { path: "/guides", changeFrequency: "weekly", priority: 0.8 },
  ...GUIDES.map((guide) => ({
    path: `/guides/${guide.slug}`,
    changeFrequency: "monthly" as const,
    priority: 0.7,
  })),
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
