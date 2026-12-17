"use client";

// Integrations — minimal tiles for the ecosystem, honestly framed.
import {
  Calendar,
  CreditCard,
  Fingerprint,
  KanbanSquare,
  MessageCircle,
  MessageSquare,
  Terminal,
  Video,
  type LucideIcon,
} from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { Reveal } from "../Reveal";

const INTEGRATIONS: { name: string; note: string; icon: LucideIcon; available: boolean }[] = [
  { name: "Google Workspace", note: "Calendar sync", icon: Calendar, available: false },
  { name: "Slack", note: "Notifications", icon: MessageSquare, available: false },
  { name: "Jira", note: "Time tracking", icon: KanbanSquare, available: false },
  { name: "Zoom", note: "Interview calls", icon: Video, available: false },
  { name: "Razorpay", note: "Payments", icon: CreditCard, available: false },
  { name: "Biometric devices", note: "Punch-in sync", icon: Fingerprint, available: true },
  { name: "WhatsApp Alerts", note: "Announcements", icon: MessageCircle, available: false },
  { name: "REST API", note: "Build your own", icon: Terminal, available: true },
];

export function Integrations() {
  return (
    <div id="integrations" className="mt-16 scroll-mt-20 border-t pt-12 sm:mt-20 sm:pt-16">
      <div className="max-w-2xl">
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-emerald-700 dark:text-emerald-400">
          Integrations
        </p>
        <h3 className="mt-3 text-balance text-2xl font-semibold tracking-tight sm:text-3xl">
          Plays well with your stack
        </h3>
        <p className="mt-3 text-pretty text-sm leading-relaxed text-muted-foreground sm:text-base">
          Connect WorkZen to the tools your company runs on. Live connections are marked
          Available - everything else is on the roadmap, not a shipped feature.
        </p>
      </div>

        <div className="mt-12 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
          {INTEGRATIONS.map((integration, i) => (
            <Reveal key={integration.name} delay={Math.min(i * 0.04, 0.2)} className="h-full">
              <div className="flex h-full items-center gap-3.5 rounded-xl border bg-card p-4 shadow-sm transition-colors hover:border-emerald-200 hover:bg-accent/40 dark:hover:border-emerald-900/60">
                <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border bg-muted/50 text-zinc-600 dark:text-zinc-300">
                  <integration.icon className="h-5 w-5" />
                </span>
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium">{integration.name}</p>
                  <p className="truncate text-xs text-muted-foreground">{integration.note}</p>
                </div>
                <span
                  className={
                    integration.available
                      ? "ml-auto shrink-0 rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-emerald-800 dark:bg-emerald-900/40 dark:text-emerald-300"
                      : "ml-auto shrink-0 rounded-full bg-muted px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-muted-foreground"
                  }
                >
                  {integration.available ? "Available" : "Roadmap"}
                </span>
              </div>
            </Reveal>
          ))}
        </div>

        <Reveal className="mt-8">
          <p className="text-center text-sm text-muted-foreground">
            Need something we haven&apos;t shipped?{" "}
            <Link
              to="/demo"
              className="font-medium text-emerald-700 underline-offset-4 hover:underline dark:text-emerald-400"
            >
              tell us what you need
            </Link>
            .
          </p>
        </Reveal>
      </div>
  );
}
