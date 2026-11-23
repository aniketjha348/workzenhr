"use client"
// Surface chunks are code-split: marketing visitors never download the
// tenant workspace or platform console; each surface bootstraps
// independently for first paint, dev compile time and cold-start cost.
import dynamic from "next/dynamic"
import { Spinner } from "@/components/hrms/spinner"

function SurfaceLoader() {
  return (
    <div className="flex min-h-screen items-center justify-center bg-white">
      <Spinner size="lg" />
    </div>
  )
}

export const LandingPage = dynamic(() => import("@/components/hrms/landing"), { loading: SurfaceLoader })
export const LoginView = dynamic(() => import("@/components/hrms/auth-views").then((m) => m.LoginView), { loading: SurfaceLoader })
export const WorkspaceFinderView = dynamic(() => import("@/components/hrms/auth-views").then((m) => m.WorkspaceFinderView), { loading: SurfaceLoader })
export const SignupView = dynamic(() => import("@/components/hrms/auth-views").then((m) => m.SignupView), { loading: SurfaceLoader })
export const PlatformApp = dynamic(() => import("@/components/hrms/platform-app"), { loading: SurfaceLoader })
export const TenantApp = dynamic(() => import("@/components/hrms/tenant-app"), { loading: SurfaceLoader })
