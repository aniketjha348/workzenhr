import React from "react";
import { cn } from "../../utils/cn";

export function AppShell({
  sidebar,
  topbar,
  children,
  className,
}: {
  sidebar?: React.ReactNode;
  topbar?: React.ReactNode;
  children: React.ReactNode;
  className?: string;
}) {
  return (
    <div className={cn("min-h-screen bg-white text-stone-900", className)}>
      {topbar}
      <div className="flex">
        {sidebar && <aside className="hidden w-56 shrink-0 border-r border-stone-200 lg:block">{sidebar}</aside>}
        <main className="min-w-0 flex-1 p-4 lg:p-6">{children}</main>
      </div>
    </div>
  );
}
