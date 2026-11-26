import type { Metadata } from "next"

/**
 * Serialise JSON-LD for `dangerouslySetInnerHTML` without allowing a payload
 * to close the script tag (`<` → `\\u003c`). Safe even when the data becomes
 * user-generated.
 */
export function safeJsonLd(data: unknown): string {
  return JSON.stringify(data).replace(/</g, "\\u003c")
}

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
