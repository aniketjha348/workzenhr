"use client";

// ERP-style theme switcher: header trigger that opens a popover with the
// full appearance controls (mode, 11 theme palettes, accent colour,
// typography, density, sidebar style, radius, glass, animation level).

import { Palette } from "lucide-react";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { AppearanceControls } from "@/components/shared/AppearanceControls";
import { cn } from "@/shared/utils/cn";

export function ThemeSwitcher({ className }: { className?: string }) {
  return (
    <Popover>
      <PopoverTrigger asChild>
        <button
          type="button"
          aria-label="Theme and appearance"
          className={cn(
            "flex h-9 w-9 items-center justify-center rounded-lg text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11",
            className
          )}
        >
          <Palette className="h-5 w-5" aria-hidden="true" />
        </button>
      </PopoverTrigger>
      <PopoverContent align="end" aria-label="Theme and appearance" className="w-[min(92vw,360px)] p-0">
        <div className="border-b px-4 py-3">
          <p className="text-sm font-semibold">Theme &amp; appearance</p>
          <p className="text-xs text-muted-foreground">Personalise palettes, type, density and sidebar style.</p>
        </div>
        <div className="max-h-[70vh] overflow-y-auto p-4">
          <AppearanceControls compact />
        </div>
      </PopoverContent>
    </Popover>
  );
}
