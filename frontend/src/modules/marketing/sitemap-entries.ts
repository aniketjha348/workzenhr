import type { MetadataRoute } from "next";
import { GUIDES } from "@/modules/marketing/content/guides";
import { COMPARISONS } from "@/modules/marketing/content/comparisons";
import { LANDING_PAGES } from "@/modules/marketing/content/landing-pages";
import { LEGAL_LAST_UPDATED_ISO } from "@/modules/marketing/legal-content";

type SitemapEntryDefinition = {
  path: string;
  changeFrequency: NonNullable<MetadataRoute.Sitemap[number]["changeFrequency"]>;
  priority: number;
  // Significant content-change date for this URL. Use a fixed date, not the
  // build/render time, so sitemap lastmod reflects content changes.
  lastModified: string;
};

// Shared content revision date for pages without a per-page content date. Update
// this when the shared marketing/legal copy changes materially.
const SITE_CONTENT_UPDATED = "2026-12-19";

// List only dedicated, server-rendered public documents. The legacy client
// router handles /demo and /careers via the root shell; listing those URLs
// would advertise duplicate SPA responses as independent pages. /resources is
// the SPA FAQ anchor and stays excluded; editorial content lives under /guides.
export const SITEMAP_ENTRY_DEFINITIONS: SitemapEntryDefinition[] = [
  { path: "/", changeFrequency: "monthly", priority: 1, lastModified: SITE_CONTENT_UPDATED },
  { path: "/hrms-software", changeFrequency: "monthly", priority: 0.9, lastModified: SITE_CONTENT_UPDATED },
  { path: "/payroll-software-india", changeFrequency: "monthly", priority: 0.9, lastModified: SITE_CONTENT_UPDATED },
  { path: "/pricing", changeFrequency: "monthly", priority: 0.9, lastModified: SITE_CONTENT_UPDATED },
  ...LANDING_PAGES.map((page) => ({
    path: `/${page.slug}`,
    changeFrequency: "monthly" as const,
    priority: 0.8,
    lastModified: SITE_CONTENT_UPDATED,
  })),
  { path: "/guides", changeFrequency: "weekly", priority: 0.8, lastModified: SITE_CONTENT_UPDATED },
  ...GUIDES.map((guide) => ({
    path: `/guides/${guide.slug}`,
    changeFrequency: "monthly" as const,
    priority: 0.7,
    lastModified: guide.updated,
  })),
  { path: "/compare", changeFrequency: "monthly", priority: 0.85, lastModified: "2026-12-22" },
  ...COMPARISONS.map((comparison) => ({
    path: `/compare/${comparison.slug}`,
    changeFrequency: "monthly" as const,
    priority: 0.85,
    lastModified: comparison.updated,
  })),
  { path: "/about", changeFrequency: "monthly", priority: 0.7, lastModified: SITE_CONTENT_UPDATED },
  { path: "/contact", changeFrequency: "monthly", priority: 0.6, lastModified: SITE_CONTENT_UPDATED },
  { path: "/evidence", changeFrequency: "monthly", priority: 0.7, lastModified: SITE_CONTENT_UPDATED },
  // Legal pages track their own revision date (LEGAL_LAST_UPDATED), not the
  // shared marketing copy date.
  { path: "/privacy", changeFrequency: "yearly", priority: 0.3, lastModified: LEGAL_LAST_UPDATED_ISO },
  { path: "/terms", changeFrequency: "yearly", priority: 0.3, lastModified: LEGAL_LAST_UPDATED_ISO },
  { path: "/security", changeFrequency: "yearly", priority: 0.3, lastModified: LEGAL_LAST_UPDATED_ISO },
  { path: "/dpa", changeFrequency: "yearly", priority: 0.3, lastModified: LEGAL_LAST_UPDATED_ISO },
];

export function buildSitemapEntries(
  siteUrl: string,
  _lastModified?: Date,
): MetadataRoute.Sitemap {
  return SITEMAP_ENTRY_DEFINITIONS.map(({ path, changeFrequency, priority, lastModified }) => ({
    url: path === "/" ? siteUrl : `${siteUrl}${path}`,
    lastModified: new Date(lastModified),
    changeFrequency,
    priority,
  }));
}
