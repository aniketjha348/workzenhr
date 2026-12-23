import type { Metadata, Viewport } from "next";
import { headers } from "next/headers";
import {
  Inter,
  JetBrains_Mono,
  Lexend,
  Noto_Sans_Devanagari,
  Outfit,
  Poppins,
  Roboto,
} from "next/font/google";
import { SITE_URL } from "@/config/app";
import { organizationJsonLd, SOCIAL_IMAGE } from "@/modules/marketing/brand-entity";
import WebVitals from "@/components/shared/WebVitals";
import { NonceProvider } from "@/shared/security/nonce-context.client";
import "./globals.css";

// Cache Components checkpoint: root layout opts out of instant-navigation
// validation (checkpoint scope — subtree validation disabled intentionally;
// revisit once the SPA is de-clientified into real routes).
export const instant = false;
// Toasts: Sonner only (mounted in app-root). The Radix toaster that used to
// mount here was dead weight — nothing called useToast().

// ERP typography options (FontStyle in src/lib/theming/appearance.ts) are all
// loaded here so AppearanceProvider can switch the UI font at runtime. Only
// the default UI font (Inter, the tokens.css default) is preloaded; the
// selectable alternates keep their @font-face rules but are fetched on demand
// when a user actually picks them, instead of costing every visitor a preload.
const inter = Inter({ variable: "--font-inter", subsets: ["latin"] });
const outfit = Outfit({ variable: "--font-outfit", subsets: ["latin"], preload: false });
const roboto = Roboto({ variable: "--font-roboto", subsets: ["latin"], weight: ["400", "500", "600", "700"], preload: false });
const poppins = Poppins({ variable: "--font-poppins", subsets: ["latin"], weight: ["400", "500", "600", "700"], preload: false });
const lexend = Lexend({ variable: "--font-lexend", subsets: ["latin"], preload: false });
const jetbrainsMono = JetBrains_Mono({
  variable: "--font-jetbrains-mono",
  weight: ["400", "500", "600"],
  subsets: ["latin"],
});

// Devanagari fallback for the Hindi locale (#48): the latin UI fonts do not
// carry Devanagari glyphs, so without this Hindi text would fall back to
// whatever system font happens to exist (often missing/tujhe tofu).
const notoSansDevanagari = Noto_Sans_Devanagari({
  variable: "--font-noto-devanagari",
  subsets: ["devanagari"],
  weight: ["400", "500", "600", "700"],
  display: "swap",
  // Only Hindi content needs these glyphs; English pages should not preload them.
  preload: false,
});

export const metadata: Metadata = {
  metadataBase: new URL(SITE_URL),
  title: {
    default: "WorkZen HR — HRMS Software in India | Payroll, Attendance & Leave",
    template: "%s — WorkZen HR",
  },
  description:
    "WorkZen HR is cloud HRMS software in India: employee records, attendance, leave, payroll with PF, ESI, PT & TDS, recruitment and performance in one secure workspace. Free plan for up to 10 employees.",
  keywords: ["HRMS software", "HRMS software in India", "best HRMS software", "payroll software India", "HR software India", "attendance management", "leave management", "payroll", "HRMS"],
  authors: [{ name: "WorkZen HR" }],
  openGraph: {
    title: "WorkZen HR — HRMS Software in India | Payroll, Attendance & Leave",
    description:
      "Cloud HRMS software in India — employees, attendance, leave, payroll with PF/ESI/PT/TDS, recruitment and performance in one secure workspace. Free plan, no credit card required.",
    siteName: "WorkZen HR",
    type: "website",
    url: SITE_URL,
    images: [SOCIAL_IMAGE],
    locale: "en_IN",
  },
  // Only the card type: Next fills title/description/images per page from that
  // page's openGraph, so subpages do not share the homepage's X preview.
  twitter: {
    card: "summary_large_image",
  },
};

export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#2563eb" },
    { media: "(prefers-color-scheme: dark)", color: "#0f172a" },
  ],
};

export default async function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  // Per-request CSP nonce from proxy.ts (#23), reused on the inline JSON-LD.
  const nonce = (await headers()).get("x-nonce") ?? undefined;
  return (
    <html
      lang="en-IN"
      suppressHydrationWarning
      className={`${inter.variable} ${outfit.variable} ${roboto.variable} ${poppins.variable} ${lexend.variable} ${jetbrainsMono.variable} ${notoSansDevanagari.variable}`}
    >
      <body className="antialiased bg-background text-foreground">
        <WebVitals />
        <NonceProvider nonce={nonce}>{children}</NonceProvider>
        {/* Structured data for search engines (static, no user data). */}
        <script
          type="application/ld+json"
          nonce={nonce}
          dangerouslySetInnerHTML={{
            __html: JSON.stringify({
              "@context": "https://schema.org",
              "@graph": [
                organizationJsonLd(),
                {
                  "@type": "WebSite",
                  "@id": `${SITE_URL}/#website`,
                  url: SITE_URL,
                  name: "WorkZen HR",
                  publisher: { "@id": `${SITE_URL}/#org` },
                  inLanguage: "en-IN",
                },
                {
                  "@type": "SoftwareApplication",
                  name: "WorkZen HR",
                  url: SITE_URL,
                  applicationCategory: "BusinessApplication",
                  operatingSystem: "Web",
                  description:
                    "HRMS software in India: employee records, attendance, leave, payroll (PF/ESI/PT/TDS configuration), recruitment, performance and documents.",
                  featureList: [
                    "Employee records and org chart",
                    "Attendance management with biometric ingestion",
                    "Leave management and accruals",
                    "Payroll with PF, ESI, professional tax and TDS",
                    "Recruitment and onboarding",
                    "Performance reviews and goals",
                    "Documents with access logs",
                  ],
                  // Pricing is managed dynamically and rendered from the public
                  // plans catalogue on /pricing. Do not publish stale hard-coded
                  // Offer values in global structured data.
                  publisher: { "@id": `${SITE_URL}/#org` },
                },
              ],
            }),
          }}
        />
      </body>
    </html>
  );
}
