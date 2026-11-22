import type { Metadata } from "next"
import { Geist, Geist_Mono } from "next/font/google"
import "./globals.css"
import { Toaster } from "@/components/ui/sonner"
import AppRoot from "@/components/hrms/app-root"

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin"],
})

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
})

export const metadata: Metadata = {
  title: {
    default: "WorkZenHR — The modern HR platform for growing companies",
    template: "%s · WorkZenHR",
  },
  description:
    "Multi-tenant HRMS SaaS: employee records, attendance, leave, Indian payroll (EPF/ESI/PT/TDS), recruitment, performance and employee self-service — with organization-level isolation.",
  keywords: ["WorkZenHR", "HRMS", "HR software", "payroll", "attendance", "leave management", "recruitment", "SaaS", "multi-tenant"],
  authors: [{ name: "WorkZenHR" }],
  icons: { icon: "/logo.svg" },
  robots: { index: true, follow: true },
  openGraph: {
    title: "WorkZenHR — The modern HR platform for growing companies",
    description: "One platform for employees, attendance, leave, payroll, recruitment and performance.",
    siteName: "WorkZenHR",
    type: "website",
  },
  twitter: {
    card: "summary",
    title: "WorkZenHR — The modern HR platform for growing companies",
    description: "Employees, attendance, leave, Indian payroll, recruitment and performance — isolated per organization.",
  },
}

export default function RootLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" suppressHydrationWarning>
      <body className={`${geistSans.variable} ${geistMono.variable} antialiased bg-white text-foreground`}>
        {children}
        <Toaster position="bottom-right" richColors closeButton />
      </body>
    </html>
  )
}
