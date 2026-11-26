"use client"

import { WWW_HOST, hostUrl } from "@/lib/host"

export function LoginFooter({ isUniversal, isPlatform, navigate }: { isUniversal: boolean; isPlatform: boolean; navigate: (to: string) => void }) {
  return (
        <div className="border-t border-stone-100 pt-4 text-center text-xs text-stone-500 space-y-1.5">
          {isUniversal ? (
            <p>
              Know your dedicated workspace address?{" "}
              <button
                type="button"
                onClick={() => navigate(hostUrl(WWW_HOST, "/finder"))}
                className="font-semibold text-emerald-700 hover:underline"
              >
                Workspace finder
              </button>
            </p>
          ) : (
            <p>
              {isPlatform ? "Not a platform admin?" : "Not your workspace?"}{" "}
              <button
                type="button"
                onClick={() => navigate(hostUrl(WWW_HOST, "/finder"))}
                className="font-semibold text-emerald-700 hover:underline"
              >
                Find your workspace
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
              Start free
            </button>
          </p>
        </div>
  )
}
