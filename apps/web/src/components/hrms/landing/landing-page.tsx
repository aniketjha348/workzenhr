"use client"

// WorkZen HR — Marketing landing page.
// Orchestrates the section modules for the home page and the multi-page
// `section` routes, keeping the shared nav, footer and demo dialog.

import { useEffect, useState } from "react"
import type { Session } from "@/components/hrms/app-root"
import { SiteNav } from "./site-nav"
import { SiteFooter } from "./site-footer"
import { DemoDialog, useDemoDialog } from "./demo-dialog"
import { HomeHero, PositioningBand, HomeFeatures } from "./home-sections"
import { WhyWorkZen } from "./why-workzen"
import { HomeProductPreview, HomeCompliancePreview } from "./home-preview-sections"
import { FullFeaturesSection } from "./feature-sections"
import { FullProductSection } from "./product-sections"
import { FullComplianceSection } from "./compliance-sections"
import { IndustriesSection, IntegrationsSection, ComparisonSection } from "./other-sections"
import { PricingSection } from "./pricing-sections"
import { FaqSection } from "./faq-section"
import { FinalCta } from "./home-cta"

export default function LandingPage({
  navigate,
  session,
  section,
}: {
  navigate: (to: string) => void
  session: Session | null
  section?: string
}) {
  const [scrolled, setScrolled] = useState(false)
  const [billingCycle, setBillingCycle] = useState<"monthly" | "annual">("monthly")

  // Multi-page mode: render only the requested section, wrapped in the same nav/footer.
  const singleSection = section && section !== "home" ? section : null
  // Home is a true home page: hero, concise previews, proof and CTA only.
  // Deep sections render only on their own route.
  const visible = (id: string) => singleSection === id
  const activeNav = singleSection

  // Book a Live Demo modal states
  const demo = useDemoDialog()
  const { setDemoOpen, setDemoSuccess } = demo

  useEffect(() => {
    const titles: Record<string, string> = {
      features: "Features",
      product: "Product",
      compliance: "Indian payroll compliance",
      industries: "Industries",
      integrations: "Integrations",
      pricing: "Pricing",
      faq: "FAQ",
      compare: "WorkZenHR vs alternatives",
    }
    document.title = singleSection ? `${titles[singleSection] || "WorkZen HR"} · WorkZenHR` : "WorkZenHR — HR and payroll for Indian organizations"
  }, [singleSection])

  useEffect(() => {
    let frame = 0
    const onScroll = () => {
      if (frame) return
      frame = window.requestAnimationFrame(() => {
        frame = 0
        setScrolled(window.scrollY > 8)
      })
    }
    onScroll()
    window.addEventListener("scroll", onScroll, { passive: true })
    window.addEventListener("resize", onScroll)
    return () => {
      if (frame) window.cancelAnimationFrame(frame)
      window.removeEventListener("scroll", onScroll)
      window.removeEventListener("resize", onScroll)
    }
  }, [singleSection])

  const openDemo = () => {
    setDemoSuccess(false)
    setDemoOpen(true)
  }

  return (
    <div className="flex min-h-screen flex-col bg-white text-stone-900">
      {/* Skip to Content Accessibility Link — focuses main without touching the
          hash (the hash router would otherwise treat #main-content as a route). */}
      <a
        href="#main-content"
        onClick={(e) => {
          e.preventDefault()
          const el = document.getElementById("main-content")
          el?.focus()
          el?.scrollIntoView()
        }}
        className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-[60] focus:rounded-md focus:border focus:border-stone-300 focus:bg-white focus:px-4 focus:py-2.5 focus:text-sm focus:font-medium focus:text-stone-900 focus:shadow-md"
      >
        Skip to content
      </a>

      {/* ---------------- 1. NAVBAR ---------------- */}
      <SiteNav navigate={navigate} session={session} scrolled={scrolled} activeNav={activeNav} />

      {/* ---------------- MAIN CONTENT ---------------- */}
      <main id="main-content" tabIndex={-1} className="flex-1 focus:outline-none">
        {/* ---------------- 2. HERO SECTION ---------------- */}
        {!singleSection && <HomeHero navigate={navigate} openDemo={openDemo} />}

        {/* ---------------- 3. POSITIONING BAND (BUILT FOR TEAMS ACROSS) ---------------- */}
        {!singleSection && <PositioningBand />}

        {/* ---------------- 4. PRODUCT FEATURES (HOME PREVIEW) ---------------- */}
        {!singleSection && <HomeFeatures navigate={navigate} />}

        {/* ---------------- 4B. PRODUCT FEATURES (FULL PAGE) ---------------- */}
        {visible("features") && <FullFeaturesSection openDemo={openDemo} />}

        {/* ---------------- 5A. PRODUCT PREVIEW (HOME) ---------------- */}
        {!singleSection && <HomeProductPreview navigate={navigate} />}

        {/* ---------------- 5B. DASHBOARD PREVIEW / COMMAND CENTER (FULL PAGE) ---------------- */}
        {visible("product") && <FullProductSection openDemo={openDemo} />}

        {/* ---------------- 6A. COMPLIANCE PREVIEW (HOME) ---------------- */}
        {!singleSection && <HomeCompliancePreview navigate={navigate} />}

        {/* ---------------- 6B. COMPLIANCE & VERSIONED PAYSLIP (FULL PAGE) ---------------- */}
        {visible("compliance") && <FullComplianceSection openDemo={openDemo} />}

        {/* ---------------- 7. WHY WORKZEN (CHOICES THAT MATTER) ---------------- */}
        {!singleSection && <WhyWorkZen />}

        {/* ---------------- 8. INDUSTRY SOLUTIONS ---------------- */}
        {visible("industries") && <IndustriesSection />}

        {/* ---------------- 8B. COMPARISON / ALTERNATIVES ---------------- */}
        {visible("compare") && <ComparisonSection />}

        {/* ---------------- 9. STACK INTEGRATIONS ---------------- */}
        {visible("integrations") && <IntegrationsSection />}

        {/* ---------------- 10. TRANSPARENT PRICING ---------------- */}
        {visible("pricing") && (
          <PricingSection
            navigate={navigate}
            billingCycle={billingCycle}
            setBillingCycle={setBillingCycle}
            openDemo={openDemo}
          />
        )}

        {/* ---------------- 11. FAQ ACCORDION ---------------- */}
        {visible("faq") && <FaqSection />}

        {/* ---------------- 12. HOME PRICING PREVIEW ---------------- */}
        {!singleSection && (
          <PricingSection
            navigate={navigate}
            billingCycle={billingCycle}
            setBillingCycle={setBillingCycle}
            openDemo={openDemo}
          />
        )}

        {/* ---------------- 13. HOME FAQ PREVIEW ---------------- */}
        {!singleSection && <FaqSection />}

        {/* ---------------- 14. FINAL CTA BAND ---------------- */}
        {!singleSection && <FinalCta navigate={navigate} />}
      </main>

      {/* ---------------- 13. FOOTER ---------------- */}
      <SiteFooter />

      {/* Interactive Book a Live Demo Modal */}
      <DemoDialog state={demo} navigate={navigate} />
    </div>
  )
}
