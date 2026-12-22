import { describe, expect, test } from "bun:test";
import { render, screen } from "@testing-library/react";
import { readFileSync } from "node:fs";
import path from "node:path";

import AboutPage, { metadata as aboutMetadata } from "@/app/about/page";
import ContactPage, { metadata as contactMetadata } from "@/app/contact/page";
import EvidencePage, { metadata as evidenceMetadata } from "@/app/evidence/page";
import {
  BRAND,
  CONTACT_CHANNELS,
  EVIDENCE_LIMITS,
  brandWebPageJsonLd,
  organizationJsonLd,
} from "@/modules/marketing/brand-entity";

function jsonLdFrom(container: HTMLElement): Record<string, unknown>[] {
  return [...container.querySelectorAll('script[type="application/ld+json"]')].map((script) =>
    JSON.parse(script.textContent ?? "{}")
  );
}

describe("Brand entity pages (#68)", () => {
  test("organization structured data carries verified contact and identity only", () => {
    const org = organizationJsonLd();
    expect(org["@id"]).toBe(`${BRAND.siteUrl}/#org`);
    expect(org.name).toBe("WorkZen HR");
    expect(org.alternateName).toBe("WorkZen HR India");
    expect(org.url).toBe(BRAND.siteUrl);
    expect(org.contactPoint).toEqual({
      "@type": "ContactPoint",
      contactType: "customer support",
      email: "support@workzenhr.in",
      availableLanguage: ["English", "Hindi"],
      areaServed: "IN",
    });
    expect(org.areaServed).toEqual({ "@type": "Country", name: "India" });
    // No fabricated reviews, ratings, awards or unknown social profiles.
    expect(JSON.stringify(org)).not.toMatch(/aggregateRating|review|award/i);
    expect("sameAs" in org).toBe(false);
  });

  test("page-level JSON-LD references the same canonical brand ids", () => {
    const about = brandWebPageJsonLd({
      path: "/about",
      name: "About",
      description: "About",
      type: "AboutPage",
    });
    expect(about["@type"]).toBe("AboutPage");
    expect(about.about).toEqual({ "@id": `${BRAND.siteUrl}/#org` });
    expect(about.isPartOf).toEqual({ "@id": `${BRAND.siteUrl}/#website` });
    expect(about.url).toBe(`${BRAND.siteUrl}/about`);
  });

  test("about page renders verified facts, non-affiliation and AboutPage JSON-LD", () => {
    const { container } = render(<AboutPage />);
    expect(aboutMetadata.alternates?.canonical).toBe("/about");
    expect(screen.getByRole("heading", { name: "About WorkZen HR", level: 1 })).toBeTruthy();
    expect(screen.getByText(/WorkZen HR \(WorkZen HR India\)/)).toBeTruthy();
    expect(screen.getByText(/not affiliated with any other company/i)).toBeTruthy();
    expect(screen.getByText(/including workzenhr\.com/i)).toBeTruthy();
    expect(screen.getAllByText("support@workzenhr.in").length).toBeGreaterThanOrEqual(1);
    // Does not claim customer logos/testimonials/ratings.
    expect(screen.getByText(/do not publish invented customer logos/i)).toBeTruthy();
    const ld = jsonLdFrom(container);
    expect(ld.some((entry) => entry["@type"] === "AboutPage")).toBe(true);
    expect(ld.some((entry) => entry["@type"] === "BreadcrumbList")).toBe(true);
  });

  test("contact page lists the official channels and FAQ JSON-LD", () => {
    const { container } = render(<ContactPage />);
    expect(contactMetadata.alternates?.canonical).toBe("/contact");
    expect(screen.getByRole("heading", { name: "Contact WorkZen HR", level: 1 })).toBeTruthy();
    for (const channel of CONTACT_CHANNELS) {
      expect(screen.getByText(channel.title)).toBeTruthy();
    }
    const emailLinks = screen.getAllByRole("link", { name: "support@workzenhr.in" });
    expect(emailLinks.some((link) => link.getAttribute("href") === "mailto:support@workzenhr.in")).toBe(true);
    expect(screen.getByRole("link", { name: "Open the demo request form" }).getAttribute("href")).toBe("/demo");
    expect(screen.getByText(/not affiliated with workzenhr\.com/i)).toBeTruthy();
    const ld = jsonLdFrom(container);
    expect(ld.some((entry) => entry["@type"] === "ContactPage")).toBe(true);
  });

  test("evidence page documents current functionality, scope and limits", () => {
    const { container } = render(<EvidencePage />);
    expect(evidenceMetadata.alternates?.canonical).toBe("/evidence");
    expect(screen.getByRole("heading", { name: "WorkZen HR product evidence", level: 1 })).toBeTruthy();
    for (const heading of [
      "HR and employee records",
      "Time and attendance",
      "Payroll and Indian statutory scope",
      "Security, data protection and operations",
    ]) {
      expect(screen.getByRole("heading", { name: heading })).toBeTruthy();
    }
    expect(screen.getByText(/work-from-home requests with server-enforced policy limits/i)).toBeTruthy();
    expect(screen.getByText(/PostgreSQL row-level security/i)).toBeTruthy();
    for (const limit of EVIDENCE_LIMITS) {
      expect(screen.getByText(limit)).toBeTruthy();
    }
    const ld = jsonLdFrom(container);
    expect(ld.some((entry) => entry["@type"] === "WebPage")).toBe(true);
  });

  test("llms.txt advertises the entity pages and brand disambiguation", () => {
    const llms = readFileSync(path.join(process.cwd(), "public", "llms.txt"), "utf8");
    for (const url of [
      "https://workzenhr.in/about",
      "https://workzenhr.in/contact",
      "https://workzenhr.in/evidence",
      "https://workzenhr.in/security",
    ]) {
      expect(llms).toContain(url);
    }
    expect(llms).toContain("support@workzenhr.in");
    expect(llms).toContain("not affiliated with workzenhr.com");
    expect(llms.toLowerCase()).toContain("work-from-home");
  });
});
