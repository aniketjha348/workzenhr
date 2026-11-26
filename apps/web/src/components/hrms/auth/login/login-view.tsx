"use client"

import { WWW_HOST, hostUrl } from "@/lib/host"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { SplitAuthShell } from "@/components/hrms/auth/shared"
import { useLoginState, type LoginMode } from "@/components/hrms/auth/login/login-state"
import { TenantNotFound, TenantSuspended, LoginHeader } from "@/components/hrms/auth/login/login-header"
import { PasswordForm } from "@/components/hrms/auth/login/password-form"
import { OtpForm } from "@/components/hrms/auth/login/otp-form"
import { LoginFooter } from "@/components/hrms/auth/login/login-footer"

export function LoginView({
  navigate,
  mode = "universal",
  workspaceSlug,
}: {
  navigate: (to: string) => void
  mode?: LoginMode
  workspaceSlug?: string
}) {
  const s = useLoginState({ navigate, mode, workspaceSlug })

  if (s.isTenant && s.tenantResolution.loaded && !s.tenantResolution.exists) {
    return <TenantNotFound navigate={navigate} workspaceSlug={workspaceSlug} />
  }

  if (s.isTenant && s.tenantResolution.loaded && s.tenantResolution.status === "SUSPENDED") {
    return <TenantSuspended navigate={navigate} workspaceSlug={workspaceSlug} />
  }

  return (
    <SplitAuthShell
      onBack={() => navigate(hostUrl(WWW_HOST, "/"))}
      backLabel="Back to home"
    >
      <div className="space-y-6">
        <LoginHeader
          isPlatform={s.isPlatform} isTenant={s.isTenant} workspaceName={s.workspaceName}
          workspaceSlug={workspaceSlug} emailHint={s.emailHint}
          authMethod={s.authMethod} setAuthMethod={s.setAuthMethod}
          setEmail={s.setEmail} setError={s.setError} emailRef={s.emailRef} navigate={navigate}
        />

        {s.isUniversal && (
          <div className="space-y-1">
            <Label htmlFor="login-workspace">Workspace <span className="font-normal text-stone-400">(optional for platform admins)</span></Label>
            <Input
              id="login-workspace"
              value={s.universalWorkspace}
              onChange={(e) => s.setUniversalWorkspace(e.target.value)}
              placeholder="your-company"
              autoComplete="organization"
              className="border-stone-200"
            />
          </div>
        )}

        {s.authMethod === "password" && (
          <PasswordForm
            email={s.email} setEmail={s.setEmail} password={s.password} setPassword={s.setPassword}
            showPassword={s.showPassword} setShowPassword={s.setShowPassword}
            error={s.error} submitting={s.submitting} emailRef={s.emailRef}
            submitPassword={s.submitPassword} setAuthMethod={s.setAuthMethod} setError={s.setError}
          />
        )}

        {s.authMethod === "otp" && (
          <OtpForm
            otpIdentifier={s.otpIdentifier} setOtpIdentifier={s.setOtpIdentifier}
            otpSent={s.otpSent} setOtpSent={s.setOtpSent} otpCode={s.otpCode} setOtpCode={s.setOtpCode}
            otpDestination={s.otpDestination} simulatedOtp={s.simulatedOtp} otpCountdown={s.otpCountdown}
            error={s.error} submitting={s.submitting} isProduction={s.isProduction}
            handleSendOtp={s.handleSendOtp}
            handleVerifyOtp={s.handleVerifyOtp} setError={s.setError}
          />
        )}

        <LoginFooter isUniversal={s.isUniversal} isPlatform={s.isPlatform} navigate={navigate} />
      </div>
    </SplitAuthShell>
  )
}
