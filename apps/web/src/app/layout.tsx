import type { Metadata } from "next"
import { Geist, Geist_Mono } from "next/font/google"
import "./globals.css"
import { Toaster } from "@/components/ui/sonner"

export const viewport = {
  width: "device-width",
  initialScale: 1,
  maximumScale: 5,
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#ffffff" },
    { media: "(prefers-color-scheme: dark)", color: "#0a0a0a" },
  ],
}

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin"],
})

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
})

export const metadata: Metadata = {
  metadataBase: new URL("https://workzenhr.in"),
  title: {
    default: "WorkZenHR — HR and payroll for Indian organizations",
    template: "%s · WorkZenHR",
  },
  description:
    "Multi-tenant HRMS SaaS: employee records, attendance, leave, Indian payroll (EPF/ESI/PT/TDS), recruitment, performance and employee self-service — with organization-level isolation.",
  keywords: ["WorkZenHR", "HRMS", "HR software India", "payroll software", "attendance management", "leave management", "recruitment ATS", "EPF ESI PT TDS", "multi-tenant SaaS", "employee self-service"],
  authors: [{ name: "WorkZenHR" }],
  creator: "WorkZenHR",
  publisher: "WorkZenHR",
  icons: { icon: "/logo.svg", apple: "/icons/icon-192.png" },
  robots: { index: true, follow: true, googleBot: { index: true, follow: true, "max-video-preview": -1, "max-image-preview": "large", "max-snippet": -1 } },
  openGraph: {
    title: "WorkZenHR — HR and payroll for Indian organizations",
    description: "One platform for employees, attendance, leave, payroll, recruitment and performance.",
    siteName: "WorkZenHR",
    type: "website",
    url: "https://workzenhr.in",
    locale: "en_IN",
    images: [{ url: "/brand/og-banner.png", width: 1200, height: 630, alt: "WorkZenHR — HR and payroll for Indian organizations" }],
  },
  twitter: {
    card: "summary_large_image",
    title: "WorkZenHR — HR and payroll for Indian organizations",
    description: "Employees, attendance, leave, Indian payroll, recruitment and performance — isolated per organization.",
    images: ["/brand/og-banner.png"],
  },
}

export default function RootLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" className={`${geistSans.variable} ${geistMono.variable}`} suppressHydrationWarning>
      <body className="min-h-screen bg-background font-sans text-foreground antialiased">
        {children}
        <Toaster position="bottom-right" richColors closeButton />
      </body>
    </html>
  )
}
