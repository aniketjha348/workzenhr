"use client";

// Public legal & trust pages (#/privacy, #/terms, #/security, #/dpa) rendered
// from `../../legal-content.ts`. Same minimal shell as the demo request page
// (logo + back-to-home header) so legal pages stay light and independent of
// the marketing home's scroll anchors.
import { useEffect } from "react";
import { ArrowLeft } from "lucide-react";
import { Logo } from "@/components/shared/Logo";
import { Link, navigate } from "@/components/layout/router.client";
import {
  LEGAL_CONTACT_EMAIL,
  LEGAL_DOCUMENTS,
  LEGAL_ROUTES,
  type LegalDocKey,
} from "../legal-content";

export function LegalPage({ doc }: { doc: LegalDocKey }) {
  const content = LEGAL_DOCUMENTS[doc];

  useEffect(() => {
    const previous = document.title;
    document.title = `${content.title} — WorkZen HR`;
    return () => {
      document.title = previous;
    };
  }, [content.title]);

  return (
    <div className="flex min-h-screen flex-col bg-background">
      <header className="mx-auto flex h-16 w-full max-w-3xl items-center justify-between px-4 sm:px-6">
        <button
          type="button"
          onClick={() => navigate("/")}
          className="inline-flex items-center gap-2 rounded-md text-sm font-medium text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Back to home
        </button>
        <Link to="/" aria-label="WorkZen HR — home" className="rounded-md outline-none focus-visible:ring-2 focus-visible:ring-ring">
          <Logo />
        </Link>
      </header>

      <main id="main-content" className="mx-auto w-full max-w-3xl flex-1 px-4 pb-16 pt-6 sm:px-6">
        <p className="text-xs font-medium uppercase tracking-wide text-primary-strong">Legal & trust</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">{content.title}</h1>
        <p className="mt-3 text-sm leading-relaxed text-muted-foreground">{content.summary}</p>
        <p className="mt-1 text-xs text-muted-foreground">Last updated {content.updated}</p>

        <nav aria-label="Legal documents" className="mt-6 flex flex-wrap gap-2">
          {LEGAL_ROUTES.map((route) => (
            <Link
              key={route.key}
              to={route.path}
              aria-current={route.key === doc ? "page" : undefined}
              className={
                route.key === doc
                  ? "rounded-full border border-primary bg-primary/10 px-3 py-1 text-xs font-medium text-primary-strong outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  : "rounded-full border px-3 py-1 text-xs font-medium text-muted-foreground outline-none transition-colors hover:border-primary/50 hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
              }
            >
              {route.label}
            </Link>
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
