import type { Metadata } from "next"

/** Per-page metadata with a self-referencing canonical (the root layout no
 * longer forces a global canonical, so each route ranks for its own URL). */
export function pageMetadata(opts: { title: string; description: string; path: string; noIndex?: boolean }): Metadata {
  return {
    title: opts.title,
    description: opts.description,
    alternates: { canonical: opts.path },
    openGraph: {
      title: `${opts.title} · WorkZenHR`,
      description: opts.description,
      url: opts.path,
    },
    ...(opts.noIndex ? { robots: { index: false, follow: true } } : {}),
  }
}
