import type { Metadata } from "next";

// Server metadata for the client-only candidate offer page (/offers/{id}).
// The offer is token-gated and per-candidate, so it must never be indexed.
export const metadata: Metadata = {
  title: "Your offer",
  description: "Review your offer details and let the hiring team know your decision.",
  robots: { index: false, follow: false },
};

export default function OfferLayout({ children }: { children: React.ReactNode }) {
  return children;
}
