"use client"

import { AlertTriangle, Eye, EyeOff, Loader2, LockKeyhole, Mail } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"

export function PasswordForm({
  email, setEmail, password, setPassword, showPassword, setShowPassword,
  error, submitting, emailRef, submitPassword, setAuthMethod, setError,
}: {
  email: string; setEmail: (v: string) => void; password: string; setPassword: (v: string) => void
  showPassword: boolean; setShowPassword: React.Dispatch<React.SetStateAction<boolean>>
  error: string | null; submitting: boolean
  emailRef: React.RefObject<HTMLInputElement | null>
  submitPassword: (e?: React.FormEvent) => Promise<void>
  setAuthMethod: (m: "password" | "otp") => void; setError: (e: string | null) => void
}) {
  return (
          <form onSubmit={submitPassword} className="space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="login-email" className="text-xs font-semibold text-stone-700">
                Work Email
              </Label>
              <div className="relative">
                <Mail className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input
                  ref={emailRef}
                  id="login-email"
                  type="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="name@company.com"
                  className="h-10 pl-9 border-stone-200 focus-visible:ring-emerald-600"
                  autoComplete="email"
                  autoFocus
                />
              </div>
            </div>

            <div className="space-y-1.5">
              <div className="flex items-center justify-between">
                <Label htmlFor="login-password" className="text-xs font-semibold text-stone-700">
                  Password
                </Label>
                <span className="flex items-center gap-3">
                  <a href="/forgot-password" className="rounded-sm text-xs font-medium text-stone-500 hover:text-stone-800 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2">
                    Forgot password?
                  </a>
                  <button
                    type="button"
                    onClick={() => { setAuthMethod("otp"); setError(null) }}
                    className="rounded-sm text-xs font-medium text-emerald-700 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
                  >
                    Sign in with OTP
                  </button>
                </span>
              </div>
              <div className="relative">
                <LockKeyhole className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input
                  id="login-password"
                  type={showPassword ? "text" : "password"}
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="Enter password"
                  className="h-10 pl-9 pr-10 border-stone-200 focus-visible:ring-emerald-600"
                  autoComplete="current-password"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((v) => !v)}
                  className="absolute right-3 top-1/2 -translate-y-1/2 rounded-sm text-stone-400 hover:text-stone-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
                  aria-label={showPassword ? "Hide password" : "Show password"}
                >
                  {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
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
              disabled={submitting}
              className="h-10 w-full bg-emerald-700 hover:bg-emerald-800 text-white font-medium"
            >
              {submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}
              {submitting ? "Signing in…" : "Sign in"}
            </Button>
          </form>
  )
}
