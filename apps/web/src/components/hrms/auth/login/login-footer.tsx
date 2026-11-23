"use client"

import { WWW_HOST, hostUrl } from "@/lib/host"

export function LoginFooter({ isUniversal, navigate }: { isUniversal: boolean; navigate: (to: string) => void }) {
  return (
        <div className="border-t border-stone-100 pt-4 text-center text-xs text-stone-500 space-y-1.5">
          {isUniversal ? (
            <p>
              Know your dedicated workspace address?{" "}
              <button
                type="button"
                onClick={() => navigate("/finder")}
                className="font-semibold text-emerald-700 hover:underline"
              >
                Workspace finder
              </button>
            </p>
          ) : (
            <p>
              Not a platform admin?{" "}
              <button
                type="button"
                onClick={() => navigate("/login")}
                className="font-semibold text-emerald-700 hover:underline"
              >
                Workspace sign-in
              </button>
            </p>
          )}
          <p>
            Need a new workspace?{" "}
            <button
              type="button"
              onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))}
              className="font-semibold text-emerald-700 hover:underline"
            >
              Start 14-day free trial
            </button>
          </p>
        </div>
  )
}
