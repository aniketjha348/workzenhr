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

const INTEGRATIONS: { name: string; note: string; icon: LucideIcon }[] = [
  { name: "Google Workspace", note: "Calendar sync", icon: Calendar },
  { name: "Slack", note: "Notifications", icon: MessageSquare },
  { name: "Jira", note: "Time tracking", icon: KanbanSquare },
  { name: "Zoom", note: "Interview calls", icon: Video },
  { name: "Razorpay", note: "Payments", icon: CreditCard },
  { name: "Biometric devices", note: "Punch-in sync", icon: Fingerprint },
  { name: "WhatsApp Alerts", note: "Announcements", icon: MessageCircle },
  { name: "REST API", note: "Build your own", icon: Terminal },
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
          Connect WorkZen to the tools your company already runs on — no middleware, no duplicate data.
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
              </div>
            </Reveal>
          ))}
        </div>

        <Reveal className="mt-8">
          <p className="text-center text-sm text-muted-foreground">
            More on the roadmap —{" "}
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
