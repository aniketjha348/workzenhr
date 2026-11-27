"use client"

// WorkZen HR — single-page marketing landing.
// All marketing sections live on one scroll. Nav links are in-page anchors.

import { useEffect, useState } from "react"
import { SiteNav } from "./site-nav"
import { SiteFooter } from "./site-footer"
import { DemoDialog, useDemoDialog } from "./demo-dialog"
import { HomeHero, PositioningBand } from "./home-sections"
import { FullFeaturesSection } from "./feature-sections"
import { FullComplianceSection } from "./compliance-sections"
import { PricingSection } from "./pricing-sections"
import { FaqSection } from "./faq-section"
import { FinalCta } from "./home-cta"
import { ProblemSection, WorkflowSection, ProofSection } from "./story-sections"

export default function LandingPage({
  navigate,
  initialSection,
}: {
  navigate: (to: string) => void
  initialSection?: string | null
}) {
  const [scrolled, setScrolled] = useState(false)
  const [billingCycle, setBillingCycle] = useState<"monthly" | "annual">("monthly")
  const [activeNav, setActiveNav] = useState<string | null>(null)

  // Deep links (/features, /pricing, /faq, /compliance) scroll after this
  // dynamically loaded surface has mounted, so the target section exists.
  useEffect(() => {
    if (!initialSection) return
    const id = window.setTimeout(() => {
      const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches
      document.getElementById(initialSection)?.scrollIntoView({
        behavior: reduceMotion ? "auto" : "smooth",
        block: "start",
      })
    }, 60)
    return () => window.clearTimeout(id)
  }, [initialSection])

  useEffect(() => {
    const ids = ["features", "compliance", "why", "pricing", "faq"]
    const onScroll = () => {
      const marker = 160
      let current: string | null = null
      for (const id of ids) {
        const el = document.getElementById(id)
        // getBoundingClientRect is viewport-relative, so the nav morph cannot
        // perturb the active-section calculation.
        if (el && el.getBoundingClientRect().top <= marker) current = id
      }
      setActiveNav(current)
    }
    onScroll()
    window.addEventListener("scroll", onScroll, { passive: true })
    return () => window.removeEventListener("scroll", onScroll)
  }, [])

  // Book a Live Demo modal states
  const demo = useDemoDialog()
  const { setDemoOpen, setDemoSuccess } = demo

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
  }, [])

  const openDemo = () => {
    setDemoSuccess(false)
    setDemoOpen(true)
  }

  return (
    <div className="marketing-shell flex min-h-screen flex-col">
      {/* Skip to Content Accessibility Link — focuses main without touching the
          hash (the hash router would otherwise treat #main-content as a route). */}
      <a
        href="#main-content"
        onClick={(e) => {
          e.preventDefault()
          const el = document.getElementById("main-content")
          el?.focus()
          el?.scrollIntoView({
            behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth",
          })
        }}
        className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-[60] focus:rounded-md focus:border focus:border-stone-300 focus:bg-white focus:px-4 focus:py-2.5 focus:text-sm focus:font-medium focus:text-stone-900 focus:shadow-md"
      >
        Skip to content
      </a>

      {/* ---------------- 1. NAVBAR ---------------- */}
      <SiteNav navigate={navigate} scrolled={scrolled} activeNav={activeNav} openDemo={openDemo} />

      {/* ---------------- MAIN CONTENT ---------------- */}
      <main id="main-content" tabIndex={-1} className="flex-1 focus:outline-none">
        {/* 1. Hero + Dashboard Preview */}
        <HomeHero navigate={navigate} openDemo={openDemo} />

        {/* 2. Target Segments & Multi-tenant Trust */}
        <PositioningBand />

        {/* 3. Problem → Connected Workflow */}
        <ProblemSection openDemo={openDemo} />
        <WorkflowSection openDemo={openDemo} />

        {/* 4. Interactive Product Walkthrough & Modules (#features) */}
        <FullFeaturesSection navigate={navigate} openDemo={openDemo} />

        {/* 5. Indian Statutory Compliance (#compliance) */}
        <FullComplianceSection navigate={navigate} openDemo={openDemo} />

        {/* 6. Proof & Architecture (#why) */}
        <ProofSection openDemo={openDemo} />

        {/* 7. Transparent Pricing & Estimator (#pricing) */}
        <PricingSection
          billingCycle={billingCycle}
          setBillingCycle={setBillingCycle}
          openDemo={openDemo}
        />

        {/* 8. FAQ (#faq) & Final CTA */}
        <FaqSection openDemo={openDemo} />
        <FinalCta openDemo={openDemo} />
      </main>

      {/* ---------------- 13. FOOTER ---------------- */}
      <SiteFooter />

      {/* Interactive Book a Live Demo Modal */}
      <DemoDialog state={demo} navigate={navigate} />
    </div>
  )
}
