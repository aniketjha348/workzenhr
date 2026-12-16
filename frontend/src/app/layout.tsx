import type { Metadata, Viewport } from "next";
import { IBM_Plex_Mono, IBM_Plex_Sans, Plus_Jakarta_Sans } from "next/font/google";
import { SITE_URL } from "@/config/app";
import { MARKETING_FAQS } from "@/modules/marketing/ui/sections/faq-data";
import WebVitals from "@/components/shared/WebVitals";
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

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en-IN" suppressHydrationWarning>
      <body
        className={`${plusJakartaSans.variable} ${ibmPlexSans.variable} ${ibmPlexMono.variable} antialiased bg-background text-foreground`}
      >
        <WebVitals />
        {children}
        {/* Structured data for search engines (static, no user data). */}
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{
            __html: JSON.stringify({
              "@context": "https://schema.org",
              "@graph": [
                {
                  "@type": "Organization",
                  "@id": `${SITE_URL}/#org`,
                  name: "WorkZen HR",
                  url: SITE_URL,
                  logo: `${SITE_URL}/icon-512.png`,
                  description:
                    "HRMS software in India — employee records, attendance, leave, payroll, recruitment and performance for Indian companies.",
                },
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
                  offers: [
                    { "@type": "Offer", name: "Starter", price: "0", priceCurrency: "INR" },
                    { "@type": "Offer", name: "Professional", price: "149", priceCurrency: "INR" },
                    { "@type": "Offer", name: "Business", price: "249", priceCurrency: "INR" },
                    { "@type": "Offer", name: "Enterprise", price: "499", priceCurrency: "INR" },
                  ],
                  publisher: { "@id": `${SITE_URL}/#org` },
                },
                {
                  "@type": "FAQPage",
                  mainEntity: MARKETING_FAQS.map((faq) => ({
                    "@type": "Question",
                    name: faq.q,
                    acceptedAnswer: { "@type": "Answer", text: faq.a },
                  })),
                },
              ],
            }),
          }}
        />
      </body>
    </html>
  );
}
