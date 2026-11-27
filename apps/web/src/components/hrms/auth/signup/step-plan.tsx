"use client"

import { AlertTriangle, Eye, EyeOff, Loader2, LockKeyhole, ShieldCheck } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { cn } from "@/lib/utils"
import { exceedsOnlinePaymentLimit, MAX_ONLINE_PAYMENT_INR, orderAmountForPlan, PLANS } from "@/lib/plans"

function estimateSeatsFromRange(size: string): number {
  if (size.startsWith("1-15")) return 15
  if (size.startsWith("16-50")) return 50
  if (size.startsWith("51-200")) return 200
  if (size.startsWith("201-500")) return 500
  if (size.startsWith("500+")) return 500
  return 25
}

export function StepPlan({
  planCode, setPlanCode, companySize, password, setPassword, showPassword, setShowPassword,
  error, submitting, submit, setStep,
}: {
  planCode: string; setPlanCode: (v: string) => void; companySize: string; password: string; setPassword: (v: string) => void
  showPassword: boolean; setShowPassword: React.Dispatch<React.SetStateAction<boolean>>
  error: string | null; submitting: boolean; submit: (e: React.FormEvent) => Promise<void>
  setStep: (s: 1 | 2 | 3) => void
}) {
  const estSeats = estimateSeatsFromRange(companySize)
  const selectedPlan = PLANS.find((p) => p.code === planCode) || PLANS[0]
  const estTotalInclGst = Math.round(orderAmountForPlan(selectedPlan, "MONTHLY", estSeats) * 1.18)
  const needsAssistedBilling = selectedPlan.priceMonthly > 0 && exceedsOnlinePaymentLimit(estTotalInclGst)
  const planCodes = PLANS.map((p) => p.code)
  const onPlanKeyDown = (e: React.KeyboardEvent<HTMLButtonElement>, index: number) => {
    if (!["ArrowDown", "ArrowUp", "ArrowRight", "ArrowLeft"].includes(e.key)) return
    e.preventDefault()
    const delta = e.key === "ArrowDown" || e.key === "ArrowRight" ? 1 : -1
    const next = (index + delta + planCodes.length) % planCodes.length
    setPlanCode(planCodes[next])
    const radios = e.currentTarget.parentElement?.querySelectorAll<HTMLButtonElement>("[role='radio']")
    radios?.[next]?.focus()
  }
  return (
          <form onSubmit={submit} className="space-y-4">
            <div className="space-y-2">
              <Label className="text-xs font-semibold text-stone-700">Selected Plan</Label>
              <div role="radiogroup" aria-label="Signup plan" className="grid grid-cols-1 gap-2">
                {PLANS.map((p, index) => ({
                  code: p.code,
                  index,
                  name: p.name,
                  price: p.priceMonthly === 0 ? "Free" : `₹${p.priceMonthly}/emp/mo`,
                  max: p.description,
                  popular: Boolean(p.popular),
                })).map((p) => (
                  <button
                    key={p.code}
                    type="button"
                    role="radio"
                    aria-checked={planCode === p.code}
                    tabIndex={planCode === p.code ? 0 : -1}
                    onClick={() => setPlanCode(p.code)}
                    onKeyDown={(e) => onPlanKeyDown(e, p.index)}
                    className={cn(
                      "flex items-center justify-between rounded-xl border p-2.5 text-left transition-all",
                      planCode === p.code
                        ? "border-emerald-600 bg-emerald-50/70 ring-1 ring-emerald-600"
                        : "border-stone-200 hover:border-stone-300 bg-white"
                    )}
                  >
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="font-semibold text-sm text-stone-900">{p.name}</span>
                        {p.popular && (
                          <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-semibold text-emerald-800">
                            Recommended
                          </span>
                        )}
                      </div>
                      <p className="text-xs text-stone-500 mt-0.5">{p.max}</p>
                    </div>
                    <span className="text-sm font-bold text-stone-900">{p.price}</span>
                  </button>
                ))}
              </div>
            </div>

            <div className="space-y-1.5">
              <Label htmlFor="signup-pwd" className="text-xs font-semibold text-stone-700">
                Admin Password <span className="text-stone-400 font-normal">(min 8 characters)</span>
              </Label>
              <div className="relative">
                <LockKeyhole className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input
                  id="signup-pwd"
                  type={showPassword ? "text" : "password"}
                  required
                  minLength={8}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="Choose strong master password"
                  className="h-10 pl-9 pr-10 border-stone-200 focus-visible:ring-emerald-600"
                  autoFocus
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((v) => !v)}
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-stone-400 hover:text-stone-700"
                  aria-label={showPassword ? "Hide password" : "Show password"}
                >
                  {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </div>

            {/* Billing & DPDP guarantee */}
            {needsAssistedBilling ? (
              <div className="rounded-lg bg-amber-50/80 p-3 text-[11px] text-amber-950 ring-1 ring-amber-200 flex items-start gap-2">
                <AlertTriangle className="h-4 w-4 text-amber-700 shrink-0 mt-0.5" />
                <span>
                  <strong>Direct / assisted billing:</strong> Based on {companySize}, your estimated monthly total exceeds the ₹{MAX_ONLINE_PAYMENT_INR.toLocaleString("en-IN")} online checkout limit. Your workspace will still be created now and our sales team will reach out to activate billing.
                </span>
              </div>
            ) : (
              <div className="rounded-lg bg-emerald-50/70 p-3 text-[11px] text-emerald-900 ring-1 ring-emerald-200/60 flex items-start gap-2">
                <ShieldCheck className="h-4 w-4 text-emerald-700 shrink-0 mt-0.5" />
                <span>
                  {selectedPlan.priceMonthly === 0 ? (
                    <><strong>Starter is free forever</strong> up to 10 employees. Upgrade only when you need payroll or advanced modules.</>
                  ) : (
                    <><strong>Instant online checkout:</strong> Complete payment via Razorpay inside Billing (up to ₹{MAX_ONLINE_PAYMENT_INR.toLocaleString("en-IN")} incl. GST) as soon as your workspace opens.</>
                  )}
                </span>
              </div>
            )}

            {error && (
              <div role="alert" className="flex items-start gap-2 rounded-lg bg-rose-50 p-3 text-xs text-rose-700 ring-1 ring-rose-200">
                <AlertTriangle className="h-4 w-4 shrink-0 text-rose-600 mt-0.5" />
                <span>{error}</span>
              </div>
            )}

            <div className="flex gap-2 pt-2">
              <Button type="button" variant="outline" onClick={() => setStep(2)} className="h-10">
                Back
              </Button>
              <Button
                type="submit"
                disabled={submitting || password.length < 8}
                className="h-10 flex-1 font-medium shadow-sm"
              >
                {submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}
                {submitting ? "Creating workspace..." : "Create your workspace"}
              </Button>
            </div>
          </form>
  )
}
