"use client";

import React, { useState } from "react";
import { cn } from "../../utils/cn";

export interface TabItem {
  key: string;
  label: string;
  content: React.ReactNode;
}

export function Tabs({ items, defaultTab, className }: { items: TabItem[]; defaultTab?: string; className?: string }) {
  const [active, setActive] = useState(defaultTab || items[0]?.key);
  return (
    <div className={cn(className)}>
      <div className="flex gap-1 border-b border-stone-200" role="tablist">
        {items.map((item) => (
          <button
            key={item.key}
            type="button"
            role="tab"
            aria-selected={active === item.key}
            onClick={() => setActive(item.key)}
            className={cn(
              "relative px-3 py-2 text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600",
              active === item.key ? "text-emerald-700" : "text-stone-500 hover:text-stone-900"
            )}
          >
            {item.label}
            {active === item.key && <span aria-hidden className="absolute inset-x-2 bottom-0 h-0.5 rounded-full bg-emerald-600" />}
          </button>
        ))}
      </div>
      <div className="pt-4" role="tabpanel">
        {items.find((i) => i.key === active)?.content}
      </div>
    </div>
  );
}
