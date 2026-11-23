"use client"

import { ArrowRight, Mail, User } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"

export function StepContact({
  ownerName, setOwnerName, email, setEmail, phone, setPhone, primaryFocus, setPrimaryFocus, setStep,
}: {
  ownerName: string; setOwnerName: (v: string) => void; email: string; setEmail: (v: string) => void
  phone: string; setPhone: (v: string) => void; primaryFocus: string; setPrimaryFocus: (v: string) => void
  setStep: (s: 1 | 2 | 3) => void
}) {
  return (
          <div className="space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="signup-owner" className="text-xs font-semibold text-stone-700">
                Your Full Name (Founder / HR Head)
              </Label>
              <div className="relative">
                <User className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input
                  id="signup-owner"
                  required
                  value={ownerName}
                  onChange={(e) => setOwnerName(e.target.value)}
                  placeholder="Aarav Mehta"
                  className="h-10 pl-9 border-stone-200 focus-visible:ring-emerald-600"
                  autoFocus
                />
              </div>
            </div>

            <div className="space-y-1.5">
              <Label htmlFor="signup-email" className="text-xs font-semibold text-stone-700">
                Work Email Address
              </Label>
              <div className="relative">
                <Mail className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input
                  id="signup-email"
                  type="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="aarav@acme.com"
                  className="h-10 pl-9 border-stone-200 focus-visible:ring-emerald-600"
                />
              </div>
            </div>

            <div className="space-y-1.5">
              <Label htmlFor="signup-phone" className="text-xs font-semibold text-stone-700">
                Mobile Phone Number <span className="text-emerald-700 font-normal">(For account recovery & onboarding assistance)</span>
              </Label>
              <div className="relative flex items-center">
                <span className="flex h-10 items-center rounded-l-md border border-r-0 border-stone-200 bg-stone-50 px-3 text-xs font-semibold text-stone-600">
                  ðŸ‡®ðŸ‡³ +91
                </span>
                <Input
                  id="signup-phone"
                  type="tel"
                  required
                  value={phone}
                  onChange={(e) => setPhone(e.target.value.replace(/[^0-9]/g, "").slice(0, 10))}
                  placeholder="99914 88166"
                  className="h-10 rounded-l-none border-stone-200 focus-visible:ring-emerald-600"
                />
              </div>
            </div>

            <div className="space-y-1.5">
              <Label htmlFor="signup-focus" className="text-xs font-semibold text-stone-700">
                Primary Module Focus
              </Label>
              <select
                id="signup-focus"
                value={primaryFocus}
                onChange={(e) => setPrimaryFocus(e.target.value)}
                className="flex h-10 w-full rounded-md border border-stone-200 bg-white px-3 py-2 text-xs text-stone-800 focus:outline-none focus:ring-2 focus:ring-emerald-600"
              >
                <option value="All-in-One HRMS Suite">All-in-One HRMS Suite</option>
                <option value="Indian Statutory Payroll & Tax (EPF/ESIC/PT/TDS)">Indian Statutory Payroll & Tax (EPF/ESIC/PT/TDS)</option>
                <option value="Geo-Fenced Mobile Attendance & Shifts">Geo-Fenced Mobile Attendance & Shifts</option>
                <option value="Leave Management & Policies">Leave Management & Policies</option>
                <option value="Recruitment & Applicant Tracking (ATS)">Recruitment & Applicant Tracking (ATS)</option>
                <option value="Performance & 360 Reviews">Performance & 360 Reviews</option>
              </select>
            </div>

            <div className="flex gap-2 pt-2">
              <Button type="button" variant="outline" onClick={() => setStep(1)} className="h-10">
                Back
              </Button>
              <Button
                type="button"
                disabled={!ownerName.trim() || !email.trim() || phone.length < 10}
                onClick={() => setStep(3)}
                className="h-10 flex-1 bg-emerald-700 hover:bg-emerald-800 text-white font-medium shadow-sm"
              >
                Continue to Plan & Security <ArrowRight className="ml-2 h-4 w-4" />
              </Button>
            </div>
          </div>
  )
}
