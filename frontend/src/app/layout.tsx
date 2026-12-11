import type { Metadata } from "next";
import { Geist, Geist_Mono } from "next/font/google";
import { SITE_URL } from "@/config/app";
import WebVitals from "@/components/shared/WebVitals";
import "./globals.css";

// Cache Components checkpoint: root layout opts out of instant-navigation
// validation (checkpoint scope — subtree validation disabled intentionally;
// revisit once the SPA is de-clientified into real routes).
export const instant = false;
// Toasts: Sonner only (mounted in app-root). The Radix toaster that used to
// mount here was dead weight — nothing called useToast().

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const metadata: Metadata = {
  metadataBase: new URL(SITE_URL),
  title: {
    default: "WorkZen HR — HR, payroll and people ops in one platform",
    template: "%s · WorkZen HR",
  },
  description:
    "WorkZen HR is a multi-tenant HRMS platform that unifies employee records, attendance, leave, payroll, recruitment and performance — purpose-built for Indian companies.",
  keywords: ["HRMS", "HR software", "payroll", "attendance", "leave management", "recruitment", "performance", "SaaS"],
  authors: [{ name: "WorkZen HR" }],
  openGraph: {
    title: "WorkZen HR — HR, payroll and people ops in one platform",
    description:
      "Run people operations for your entire company — employees, attendance, leave, payroll, recruitment and performance in one secure workspace.",
    siteName: "WorkZen HR",
    type: "website",
    url: SITE_URL,
  },
  twitter: {
    card: "summary_large_image",
    title: "WorkZen HR — HR, payroll and people ops in one platform",
    description: "The multi-tenant HRMS platform purpose-built for Indian companies.",
  },
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en" suppressHydrationWarning>
      <body
        className={`${geistSans.variable} ${geistMono.variable} antialiased bg-background text-foreground`}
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
                  description:
                    "HR, payroll and people ops in one platform — employee records, attendance, leave, payroll, recruitment and performance for Indian companies.",
                },
                {
                  "@type": "SoftwareApplication",
                  name: "WorkZen HR",
                  applicationCategory: "BusinessApplication",
                  operatingSystem: "Web",
                  description:
                    "Multi-tenant HRMS: employees, attendance, leave, payroll (PF/ESI/PT/TDS configuration), recruitment, performance and documents.",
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
