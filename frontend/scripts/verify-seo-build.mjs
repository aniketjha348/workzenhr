// Post-build SEO guard: fails a production build if generated output contains
// the placeholder workzenhr.example domain, or if robots/sitemap do not point
// at the configured production origin.
import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { resolveSiteUrl } from "../src/config/site-url.ts";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const nextDir = path.join(root, ".next");

function fail(message) {
  console.error(`verify-seo-build: ${message}`);
  process.exit(1);
}

const rawDomain = process.env.NEXT_PUBLIC_SITE_ORIGIN ?? process.env.NEXT_PUBLIC_BASE_DOMAIN;
if (!rawDomain || !rawDomain.trim()) {
  fail("NEXT_PUBLIC_SITE_ORIGIN or NEXT_PUBLIC_BASE_DOMAIN must be set for production builds.");
}
let origin;
try {
  origin = resolveSiteUrl(rawDomain, "production");
} catch (error) {
  fail(error instanceof Error ? error.message : String(error));
}

function walkFiles(dir) {
  const out = [];
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...walkFiles(full));
    else if (entry.isFile()) out.push(full);
  }
  return out;
}

const scanRoots = [path.join(nextDir, "server"), path.join(nextDir, "static")];
const scanFiles = [];
for (const scanRoot of scanRoots) {
  try {
    if (statSync(scanRoot).isDirectory()) scanFiles.push(...walkFiles(scanRoot));
  } catch {
    // Optional build output directory.
  }
}
try {
  for (const entry of readdirSync(nextDir, { withFileTypes: true })) {
    if (entry.isFile()) scanFiles.push(path.join(nextDir, entry.name));
  }
} catch {
  fail("missing .next build output — run next build first.");
}

const placeholder = Buffer.from("workzenhr.example");
const offenders = [];
for (const file of scanFiles) {
  const content = readFileSync(file);
  if (content.includes(placeholder)) {
    offenders.push(path.relative(root, file).replace(/\\/g, "/"));
  }
}
if (offenders.length > 0) {
  fail(
    `production build emits the placeholder domain workzenhr.example in:\n  ${offenders.join("\n  ")}`,
  );
}

const robotsBodyPath = path.join(nextDir, "server/app/robots.txt.body");
const sitemapBodyPath = path.join(nextDir, "server/app/sitemap.xml.body");
if (!statSync(robotsBodyPath, { throwIfNoEntry: false })) {
  fail("missing generated robots.txt output.");
}
if (!statSync(sitemapBodyPath, { throwIfNoEntry: false })) {
  fail("missing generated sitemap.xml output.");
}

const robots = readFileSync(robotsBodyPath, "utf8");
if (!robots.includes(`Sitemap: ${origin}/sitemap.xml`)) {
  fail(`robots.txt sitemap directive does not point at ${origin}/sitemap.xml.`);
}
if (!robots.includes(`Host: ${origin}`)) {
  fail(`robots.txt host directive does not point at ${origin}.`);
}
if (/\.example(?:\b|\/)/i.test(robots) || /localhost|127\.0\.0\.1/i.test(robots)) {
  fail("robots.txt contains an invalid/non-production origin.");
}

const sitemap = readFileSync(sitemapBodyPath, "utf8");
const locs = [...sitemap.matchAll(/<loc>([^<]+)<\/loc>/g)].map((match) => match[1].trim());
if (locs.length === 0) {
  fail("sitemap.xml contains no <loc> entries.");
}
for (const loc of locs) {
  if (loc !== origin && !loc.startsWith(`${origin}/`)) {
    fail(`sitemap.xml contains a URL outside ${origin}: ${loc}`);
  }
  if (/\.example(?:\b|\/)/i.test(loc) || /localhost|127\.0\.0\.1/i.test(loc)) {
    fail(`sitemap.xml contains an invalid/non-production URL: ${loc}`);
  }
}

console.log(`verify-seo-build: OK (${origin}, ${locs.length} sitemap URLs)`);
