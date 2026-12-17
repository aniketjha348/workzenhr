import type { Metadata, Viewport } from "next";
import { headers } from "next/headers";
import { IBM_Plex_Mono, IBM_Plex_Sans, Noto_Sans_Devanagari, Plus_Jakarta_Sans } from "next/font/google";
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

const plusJakartaSans = Plus_Jakarta_Sans({
  variable: "--font-plus-jakarta-sans",
  subsets: ["latin"],
});

const ibmPlexSans = IBM_Plex_Sans({
  variable: "--font-ibm-plex-sans",
  subsets: ["latin"],
});

const ibmPlexMono = IBM_Plex_Mono({
  variable: "--font-ibm-plex-mono",
  weight: ["400", "500", "600"],
  subsets: ["latin"],
});

// Devanagari fallback for the Hindi locale (#48): Plus Jakarta Sans and IBM
// Plex Sans only carry latin subsets, so without this Hindi text would fall
// back to whatever system font happens to exist (often missing/tujhe tofu).
const notoSansDevanagari = Noto_Sans_Devanagari({
  variable: "--font-noto-devanagari",
  subsets: ["devanagari"],
  weight: ["400", "500", "600", "700"],
  display: "swap",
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
  twitter: {
    card: "summary_large_image",
    title: "WorkZen HR — HRMS Software in India | Payroll, Attendance & Leave",
    description: "Cloud HRMS software in India: attendance, leave, payroll with PF/ESI/PT/TDS, recruitment and performance in one workspace.",
  },
};

export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#0b6b50" },
    { media: "(prefers-color-scheme: dark)", color: "#052e22" },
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
    <html lang="en-IN" suppressHydrationWarning>
      <body
        className={`${plusJakartaSans.variable} ${ibmPlexSans.variable} ${ibmPlexMono.variable} ${notoSansDevanagari.variable} antialiased bg-background text-foreground`}
      >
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
