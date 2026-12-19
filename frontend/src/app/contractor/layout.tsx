import type { Metadata } from "next";

// Server metadata for the client-only contractor portal (/contractor).
// The page itself is a "use client" shell (the credential is read after
// mount), so metadata cannot live in page.tsx. Titles are per-route.
export const metadata: Metadata = {
  title: "Contractor portal",
  description: "Submit timesheets, expenses and invoices for your contractor engagement.",
  robots: { index: false, follow: false },
};

export default function ContractorLayout({ children }: { children: React.ReactNode }) {
  return children;
}
