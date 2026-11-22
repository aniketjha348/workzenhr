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
    default: "Meridian HR — The modern HR platform for growing companies",
    template: "%s · Meridian HR",
  },
  description:
    "Multi-tenant HRMS SaaS: employee records, attendance, leave, Indian payroll (EPF/ESI/PT/TDS), recruitment, performance and employee self-service — with organization-level isolation.",
  keywords: ["HRMS", "HR software", "payroll", "attendance", "leave management", "recruitment", "SaaS", "multi-tenant"],
  authors: [{ name: "Meridian HR" }],
  icons: { icon: "/logo.svg" },
  openGraph: {
    title: "Meridian HR — The modern HR platform for growing companies",
    description: "One platform for employees, attendance, leave, payroll, recruitment and performance.",
    siteName: "Meridian HR",
    type: "website",
  },
}

export default function RootLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" suppressHydrationWarning>
      <body className={`${geistSans.variable} ${geistMono.variable} antialiased bg-white text-foreground`}>
        {children}
        <Toaster position="top-right" richColors closeButton />
      </body>
    </html>
  )
}
