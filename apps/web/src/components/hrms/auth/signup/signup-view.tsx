"use client"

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
          <p className="text-xs font-medium text-emerald-800">
            Free forever up to 10 employees, no credit card required
          </p>
          <h1 className="mt-1.5 text-2xl font-bold tracking-tight text-stone-900">
            Create your WorkZen workspace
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
                  ? "border-b-2 border-emerald-800 pb-1 font-bold text-emerald-800"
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
            planCode={s.planCode} setPlanCode={s.setPlanCode} companySize={s.companySize}
            password={s.password} setPassword={s.setPassword}
            showPassword={s.showPassword} setShowPassword={s.setShowPassword} error={s.error}
            submitting={s.submitting} submit={s.submit} setStep={s.setStep}
          />
        )}
      </div>
    </SplitAuthShell>
  )
}
