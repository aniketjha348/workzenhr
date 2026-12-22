import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { COMPARISONS, findComparison } from "@/modules/marketing/content/comparisons";
import { ComparisonDetailView } from "@/modules/marketing/ui/landing/ComparisonViews";

export function generateStaticParams() {
  return COMPARISONS.map((c) => ({ slug: c.slug }));
}

export async function generateMetadata({
  params,
}: {
  params: Promise<{ slug: string }>;
}): Promise<Metadata> {
  const { slug } = await params;
  const page = findComparison(slug);
  if (!page) return {};
  return {
    title: page.metaTitle,
    description: page.metaDescription,
    alternates: { canonical: `/compare/${page.slug}` },
    openGraph: {
      title: page.metaTitle,
      description: page.metaDescription,
      url: `${SITE_URL}/compare/${page.slug}`,
      images: [SOCIAL_IMAGE],
      siteName: "WorkZen HR",
      locale: "en_IN",
      type: "article",
    },
  };
}

export default async function CompareDetailPage({
  params,
}: {
  params: Promise<{ slug: string }>;
}) {
  const { slug } = await params;
  const page = findComparison(slug);
  if (!page) notFound();
  return <ComparisonDetailView page={page} />;
}
