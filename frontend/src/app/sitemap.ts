import type { MetadataRoute } from "next";
import { cacheLife } from "next/cache";
import { SITE_URL } from "@/config/app";
import { buildSitemapEntries } from "@/modules/marketing/sitemap-entries";

export default async function sitemap(): Promise<MetadataRoute.Sitemap> {
  "use cache";
  cacheLife("max");
  // lastmod values come from content revision dates, not render time.
  return buildSitemapEntries(SITE_URL);
}
