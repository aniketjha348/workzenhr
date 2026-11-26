"use client"

import { AlertTriangle, ArrowRight, Check, Hash, Loader2, Mail, Phone, RefreshCw, Smartphone } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"

export function OtpForm({
  otpIdentifier, setOtpIdentifier, otpSent, setOtpSent, otpCode, setOtpCode,
  otpDestination, simulatedOtp, otpCountdown, error, submitting, isProduction,
  handleSendOtp, handleVerifyOtp, setError,
}: {
  otpIdentifier: string; setOtpIdentifier: (v: string) => void
  otpSent: boolean; setOtpSent: (v: boolean) => void; otpCode: string; setOtpCode: (v: string) => void
  otpDestination: string | null; simulatedOtp: string | null; otpCountdown: number
  error: string | null; submitting: boolean; isProduction: boolean
  handleSendOtp: (e?: React.FormEvent) => Promise<void>
  handleVerifyOtp: (e?: React.FormEvent) => Promise<void>
  setError: (e: string | null) => void
}) {
  const looksLikePhone = !otpIdentifier.includes("@") && otpIdentifier.replace(/\D/g, "").length >= 6
  return (
          <div className="space-y-4">
            {!otpSent ? (
              <form onSubmit={handleSendOtp} className="space-y-4">
                <div className="space-y-1.5">
                  <div className="flex items-center justify-between">
                    <Label htmlFor="otp-identifier" className="text-xs font-semibold text-stone-700">
                      Work Email or 10-Digit Mobile Number
                    </Label>
                    <span className="text-[11px] text-stone-500">Passwordless OTP</span>
                  </div>
                  <div className="relative">
                    {looksLikePhone ? (
                      <Phone className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-emerald-600" />
                    ) : (
                      <Mail className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                    )}
                    <Input
                      id="otp-identifier"
                      type="text"
                      required
                      value={otpIdentifier}
                      onChange={(e) => setOtpIdentifier(e.target.value)}
                      placeholder="e.g. name@company.com or 9991488166"
                      className="h-10 pl-9 border-stone-200 focus-visible:ring-emerald-600"
                      autoFocus
                    />
                  </div>
                  <p className="flex items-center gap-1.5 text-[11px] text-stone-500">
                    {looksLikePhone ? (
                      <><Smartphone className="h-3 w-3 text-emerald-600" /> We&apos;ll text the code to this mobile number</>
                    ) : (
                      <><Mail className="h-3 w-3 text-stone-400" /> We&apos;ll email the code to this address</>
                    )}
                  </p>
                </div>

                {error && (
                  <div role="alert" className="flex items-start gap-2 rounded-lg bg-rose-50 p-3 text-xs text-rose-700 ring-1 ring-rose-200">
                    <AlertTriangle className="h-4 w-4 shrink-0 text-rose-600 mt-0.5" />
                    <span>{error}</span>
                  </div>
                )}

                <Button
                  type="submit"
                  disabled={submitting || !otpIdentifier.trim()}
                  className="h-10 w-full bg-emerald-700 hover:bg-emerald-800 text-white font-medium"
                >
                  {submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <ArrowRight className="mr-2 h-4 w-4" />}
                  {submitting ? "Sending OTP…" : "Send 6-Digit OTP"}
                </Button>
              </form>
            ) : (
              <form onSubmit={handleVerifyOtp} className="space-y-4">
                <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-3 text-xs text-emerald-900">
                  <div className="flex items-center justify-between">
                    <span className="font-semibold text-emerald-950">Code sent to:</span>
                    <button
                      type="button"
                      onClick={() => {
                        setOtpSent(false)
                        setError(null)
                      }}
                      className="rounded-sm text-[11px] font-semibold text-emerald-700 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
                    >
                      Change
                    </button>
                  </div>
                  <p className="mt-1 font-mono font-medium text-emerald-800">{otpDestination}</p>
                </div>

                {/* Dev Mode Simulated OTP Banner */}
                {!isProduction && simulatedOtp && (
                  <div className="flex items-center justify-between rounded-lg border border-amber-300 bg-amber-50 px-3 py-2 text-xs text-amber-900">
                    <div>
                      <span className="font-semibold">Simulated OTP: </span>
                      <span className="font-mono font-bold tracking-wider">{simulatedOtp}</span>
                    </div>
                    <button
                      type="button"
                      onClick={() => {
                        setOtpCode(simulatedOtp)
                        setError(null)
                      }}
                      className="rounded bg-amber-200 px-2 py-0.5 text-[11px] font-semibold text-amber-900 hover:bg-amber-300 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
                    >
                      Fill Code
                    </button>
                  </div>
                )}

                <div className="space-y-1.5">
                  <Label htmlFor="otp-code" className="text-xs font-semibold text-stone-700">
                    Enter 6-Digit Code
                  </Label>
                  <div className="relative">
                    <Hash className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                    <Input
                      id="otp-code"
                      type="text"
                      inputMode="numeric"
                      pattern="[0-9]*"
                      maxLength={6}
                      required
                      value={otpCode}
                      onChange={(e) => setOtpCode(e.target.value.replace(/\D/g, "").slice(0, 6))}
                      placeholder="• • • • • •"
                      className="h-11 pl-9 text-center font-mono text-lg font-bold tracking-[0.3em] border-stone-200 focus-visible:ring-emerald-600"
                      autoFocus
                    />
                  </div>
                </div>

                {error && (
                  <div role="alert" className="flex items-start gap-2 rounded-lg bg-rose-50 p-3 text-xs text-rose-700 ring-1 ring-rose-200">
                    <AlertTriangle className="h-4 w-4 shrink-0 text-rose-600 mt-0.5" />
                    <span>{error}</span>
                  </div>
                )}

                <Button
                  type="submit"
                  disabled={submitting || otpCode.length < 6}
                  className="h-10 w-full bg-emerald-700 hover:bg-emerald-800 text-white font-medium"
                >
                  {submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <Check className="mr-2 h-4 w-4" />}
                  {submitting ? "Verifying Code…" : "Verify & Sign In"}
                </Button>

                <div className="flex items-center justify-between text-xs text-stone-500 pt-1">
                  <button
                    type="button"
                    onClick={() => {
                      setOtpSent(false)
                      setOtpCode("")
                    }}
                    className="rounded-sm hover:text-stone-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
                  >
                    ← Back
                  </button>
                  {otpCountdown > 0 ? (
                    <span className="text-stone-400">Resend code in {otpCountdown}s</span>
                  ) : (
                    <button
                      type="button"
                      onClick={handleSendOtp}
                      disabled={submitting}
                      className="inline-flex items-center gap-1 rounded-sm font-semibold text-emerald-700 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
                    >
                      <RefreshCw className="h-3 w-3" /> Resend OTP
                    </button>
                  )}
                </div>
              </form>
            )}
          </div>
  )
}
