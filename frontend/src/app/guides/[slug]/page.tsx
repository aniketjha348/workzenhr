import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { SITE_URL } from "@/config/app";
import { SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import { findGuide, GUIDES } from "@/modules/marketing/content/guides";
import { GuideArticleView } from "@/modules/marketing/ui/landing/GuideViews";

type GuidePageProps = { params: Promise<{ slug: string }> };

export function generateStaticParams() {
  return GUIDES.map((guide) => ({ slug: guide.slug }));
}

export async function generateMetadata({ params }: GuidePageProps): Promise<Metadata> {
  const { slug } = await params;
  const guide = findGuide(slug);
  if (!guide) return {};
  const url = `${SITE_URL}/guides/${guide.slug}`;
  return {
    title: guide.metaTitle,
    description: guide.metaDescription,
    alternates: { canonical: `/guides/${guide.slug}` },
    openGraph: {
      title: guide.metaTitle,
      description: guide.ogDescription,
      url,
      images: [SOCIAL_IMAGE],
      siteName: "WorkZen HR",
      locale: "en_IN",
      type: "article",
      publishedTime: guide.published,
      modifiedTime: guide.updated,
      authors: ["WorkZen HR"],
    },
  };
}

export default async function GuidePage({ params }: GuidePageProps) {
  const { slug } = await params;
  const guide = findGuide(slug);
  if (!guide) notFound();
  return <GuideArticleView guide={guide} />;
}
