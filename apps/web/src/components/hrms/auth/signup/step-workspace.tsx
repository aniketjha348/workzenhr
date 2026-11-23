"use client"

import { AlertTriangle, ArrowRight, Building2, Check } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { ROOT_DOMAIN } from "@/lib/host"
import { cn } from "@/lib/utils"

export function StepWorkspace({
  orgName, handleOrgNameChange, slug, setSlug, setSlugTouched, slugState, slugOk,
  industry, setIndustry, companySize, setCompanySize, setStep,
}: {
  orgName: string; handleOrgNameChange: (v: string) => void
  slug: string; setSlug: (v: string) => void; setSlugTouched: (v: boolean) => void
  slugState: { checking: boolean; available: boolean | null; error: string | null; subdomain?: string }
  slugOk: boolean; industry: string; setIndustry: (v: string) => void
  companySize: string; setCompanySize: (v: string) => void; setStep: (s: 1 | 2 | 3) => void
}) {
  return (
          <div className="space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="signup-org" className="text-xs font-semibold text-stone-700">
                Organization / Company Name
              </Label>
              <div className="relative">
                <Building2 className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input
                  id="signup-org"
                  required
                  value={orgName}
                  onChange={(e) => handleOrgNameChange(e.target.value)}
                  placeholder="Acme Technologies Pvt. Ltd."
                  className="h-10 pl-9 border-stone-200 focus-visible:ring-emerald-600"
                  autoFocus
                />
              </div>
            </div>

            <div className="space-y-1.5">
              <Label htmlFor="signup-slug" className="text-xs font-semibold text-stone-700">
                Dedicated Workspace Subdomain
              </Label>
              <div className="flex items-center">
                <Input
                  id="signup-slug"
                  required
                  value={slug}
                  onChange={(e) => {
                    setSlugTouched(true)
                    setSlug(e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, "").slice(0, 30))
                  }}
                  placeholder="acme"
                  className={cn(
                    "h-10 rounded-r-none border-stone-200 font-medium focus-visible:ring-emerald-600",
                    slugState.available === false && "border-rose-300"
                  )}
                />
                <span className="flex h-10 items-center rounded-r-md border border-l-0 border-stone-200 bg-stone-50 px-3 font-mono text-xs text-stone-500">
                  .{ROOT_DOMAIN}
                </span>
              </div>
              <div className="min-h-[22px] text-xs pt-0.5" aria-live="polite">
                {slugState.checking && <span className="text-stone-400">Verifying availability…</span>}
                {!slugState.checking && slugOk && (
                  <span className="inline-flex items-center gap-1 font-medium text-emerald-700">
                    <Check className="h-3.5 w-3.5" />
                    {slug}.{ROOT_DOMAIN} is available!
                  </span>
                )}
                {!slugState.checking && slugState.available === false && (
                  <span className="inline-flex items-center gap-1 text-rose-600">
                    <AlertTriangle className="h-3.5 w-3.5" />
                    {slugState.error || "That subdomain is already taken."}
                  </span>
                )}
              </div>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div className="space-y-1.5">
                <Label htmlFor="signup-industry" className="text-xs font-semibold text-stone-700">
                  Industry Sector
                </Label>
                <select
                  id="signup-industry"
                  value={industry}
                  onChange={(e) => setIndustry(e.target.value)}
                  className="flex h-10 w-full rounded-md border border-stone-200 bg-white px-3 py-2 text-xs text-stone-800 focus:outline-none focus:ring-2 focus:ring-emerald-600"
                >
                  <option value="IT & Software Development">IT & Software</option>
                  <option value="Manufacturing & Engineering">Manufacturing</option>
                  <option value="Retail, FMCG & E-Commerce">Retail & E-Commerce</option>
                  <option value="Healthcare & Pharmaceuticals">Healthcare & Pharma</option>
                  <option value="Banking & Financial Services">Banking & Finance</option>
                  <option value="Education & EdTech">Education</option>
                  <option value="Professional Services & Consulting">Professional Services</option>
                  <option value="Logistics & Transportation">Logistics & Supply Chain</option>
                  <option value="Hospitality & Tourism">Hospitality</option>
                  <option value="Other">Other</option>
                </select>
              </div>

              <div className="space-y-1.5">
                <Label htmlFor="signup-size" className="text-xs font-semibold text-stone-700">
                  Company Team Size
                </Label>
                <select
                  id="signup-size"
                  value={companySize}
                  onChange={(e) => setCompanySize(e.target.value)}
                  className="flex h-10 w-full rounded-md border border-stone-200 bg-white px-3 py-2 text-xs text-stone-800 focus:outline-none focus:ring-2 focus:ring-emerald-600"
                >
                  <option value="1-15 employees">1 - 15 employees (Startup)</option>
                  <option value="16-50 employees">16 - 50 employees (Growing)</option>
                  <option value="51-200 employees">51 - 200 employees (Mid-Market)</option>
                  <option value="201-500 employees">201 - 500 employees (Scale-up)</option>
                  <option value="500+ employees">500+ employees (Enterprise)</option>
                </select>
              </div>
            </div>

            <Button
              type="button"
              disabled={!orgName.trim() || !slugOk}
              onClick={() => setStep(2)}
              className="h-10 w-full bg-emerald-700 hover:bg-emerald-800 text-white font-medium shadow-sm mt-2"
            >
              Continue to Contact Details <ArrowRight className="ml-2 h-4 w-4" />
            </Button>
          </div>
  )
}
