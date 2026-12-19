import type { Metadata } from "next";

// Server metadata for the client-only preboarding page (/preboarding/{id}).
// The form is token-gated and contains PII, so it must never be indexed.
export const metadata: Metadata = {
  title: "Preboarding details",
  description: "Confirm your personal, bank and tax details before your joining date.",
  robots: { index: false, follow: false },
};

export default function PreboardingLayout({ children }: { children: React.ReactNode }) {
  return children;
}
