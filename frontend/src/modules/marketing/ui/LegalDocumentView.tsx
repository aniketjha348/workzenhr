// Server-renderable legal & trust document view used by the standalone
// /privacy, /terms, /security and /dpa routes so these pages work without
// JavaScript. Mirrors the client `LegalPage` shell; uses plain anchors and no
// client hooks so the HTML is complete at first byte.
import { Logo } from "@/components/shared/Logo";
import {
  LEGAL_CONTACT_EMAIL,
  LEGAL_DOCUMENTS,
  LEGAL_ROUTES,
  type LegalDocKey,
} from "../legal-content";

export function LegalDocumentView({ doc }: { doc: LegalDocKey }) {
  const content = LEGAL_DOCUMENTS[doc];

  return (
    <div className="flex min-h-screen flex-col bg-background">
      <header className="mx-auto flex h-16 w-full max-w-3xl items-center justify-between px-4 sm:px-6">
        <a
          href="/"
          className="inline-flex items-center gap-2 rounded-md text-sm font-medium text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
        >
          <span aria-hidden="true">&larr;</span>
          Back to home
        </a>
        <a href="/" aria-label="WorkZen HR — home" className="rounded-md outline-none focus-visible:ring-2 focus-visible:ring-ring">
          <Logo />
        </a>
      </header>

      <main id="main-content" className="mx-auto w-full max-w-3xl flex-1 px-4 pb-16 pt-6 sm:px-6">
        <p className="text-xs font-medium uppercase tracking-wide text-primary-strong">Legal &amp; trust</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">{content.title}</h1>
        <p className="mt-3 text-sm leading-relaxed text-muted-foreground">{content.summary}</p>
        <p className="mt-1 text-xs text-muted-foreground">Last updated {content.updated}</p>

        <nav aria-label="Legal documents" className="mt-6 flex flex-wrap gap-2">
          {LEGAL_ROUTES.map((route) => (
            <a
              key={route.key}
              href={route.path}
              aria-current={route.key === doc ? "page" : undefined}
              className={
                route.key === doc
                  ? "rounded-full border border-primary bg-primary/10 px-3 py-1 text-xs font-medium text-primary-strong outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  : "rounded-full border px-3 py-1 text-xs font-medium text-muted-foreground outline-none transition-colors hover:border-primary/50 hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
              }
            >
              {route.label}
            </a>
          ))}
        </nav>

        <div className="mt-10 space-y-8">
          {content.sections.map((section) => (
            <section key={section.heading}>
              <h2 className="text-lg font-semibold tracking-tight">{section.heading}</h2>
              {section.paragraphs?.map((paragraph) => (
                <p key={paragraph} className="mt-2 text-sm leading-relaxed text-muted-foreground">
                  {paragraph}
                </p>
              ))}
              {section.bullets && (
                <ul className="mt-2 list-disc space-y-1.5 pl-5 text-sm leading-relaxed text-muted-foreground">
                  {section.bullets.map((bullet) => (
                    <li key={bullet}>{bullet}</li>
                  ))}
                </ul>
              )}
            </section>
          ))}
        </div>

        <div className="mt-12 rounded-lg border bg-muted/30 p-4 text-sm text-muted-foreground">
          Questions about this document? Contact{" "}
          <a href={`mailto:${LEGAL_CONTACT_EMAIL}`} className="font-medium text-primary-strong hover:underline">
            {LEGAL_CONTACT_EMAIL}
          </a>
          .
        </div>
      </main>
    </div>
  );
}
