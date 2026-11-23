"use client"

import { Sparkles } from "lucide-react"
import { SplitAuthShell } from "@/components/hrms/auth/shared"
import { useSignupState } from "@/components/hrms/auth/signup/signup-state"
import { cn } from "@/lib/utils"
import { StepWorkspace } from "@/components/hrms/auth/signup/step-workspace"
import { StepContact } from "@/components/hrms/auth/signup/step-contact"
import { StepPlan } from "@/components/hrms/auth/signup/step-plan"

export function SignupView({ navigate }: { navigate: (to: string) => void }) {
  const s = useSignupState({ navigate })

  return (
    <SplitAuthShell onBack={() => navigate("/")} backLabel="Back to home">
      <div className="space-y-6">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-emerald-700">
            <Sparkles className="h-3.5 w-3.5" />
            14-Day Full Free Trial · No Credit Card Required
          </div>
          <h1 className="mt-1 text-2xl font-bold tracking-tight text-stone-900">
            Start your free WorkZen workspace
          </h1>
          <p className="mt-1 text-sm text-stone-600">
            Provision an isolated tenant environment for your organization in seconds.
          </p>
        </div>

        {/* 3-Step Wizard Indicator */}
        <div className="flex items-center justify-between border-b border-stone-200 pb-3 text-xs font-semibold">
          {[
            { num: 1, label: "1. Workspace & Org" },
            { num: 2, label: "2. Contact & Team" },
            { num: 3, label: "3. Plan & Security" },
          ].map((item) => (
            <button
              key={item.num}
              type="button"
              disabled={item.num > s.step}
              onClick={() => {
                if (item.num < s.step) s.setStep(item.num as 1 | 2 | 3)
              }}
              className={cn(
                "transition-colors",
                s.step === item.num
                  ? "text-emerald-700 font-bold border-b-2 border-emerald-700 pb-1"
                  : s.step > item.num
                  ? "text-stone-800"
                  : "text-stone-400"
              )}
            >
              {item.label}
            </button>
          ))}
        </div>

        {s.step === 1 && (
          <StepWorkspace
            orgName={s.orgName} handleOrgNameChange={s.handleOrgNameChange} slug={s.slug}
            setSlug={s.setSlug} setSlugTouched={s.setSlugTouched} slugState={s.slugState} slugOk={s.slugOk}
            industry={s.industry} setIndustry={s.setIndustry} companySize={s.companySize}
            setCompanySize={s.setCompanySize} setStep={s.setStep}
          />
        )}

        {s.step === 2 && (
          <StepContact
            ownerName={s.ownerName} setOwnerName={s.setOwnerName} email={s.email} setEmail={s.setEmail}
            phone={s.phone} setPhone={s.setPhone} primaryFocus={s.primaryFocus}
            setPrimaryFocus={s.setPrimaryFocus} setStep={s.setStep}
          />
        )}

        {s.step === 3 && (
          <StepPlan
            planCode={s.planCode} setPlanCode={s.setPlanCode} password={s.password} setPassword={s.setPassword}
            showPassword={s.showPassword} setShowPassword={s.setShowPassword} error={s.error}
            submitting={s.submitting} submit={s.submit} setStep={s.setStep}
          />
        )}

        <div className="border-t border-stone-100 pt-4 text-center text-xs text-stone-500">
          Already registered?{" "}
          <button
            type="button"
            onClick={() => navigate("/login")}
            className="font-semibold text-emerald-700 hover:underline"
          >
            Find your workspace
          </button>
        </div>
      </div>
    </SplitAuthShell>
  )
}
