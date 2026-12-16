"use client";

// Extracted from tenant-app.tsx in Wave 20 (plan sections 5.11/6/13.1).
import { Sun, Moon } from "lucide-react";
import { useTheme } from "next-themes";
import { cn } from "@/shared/utils/cn";

export function ThemeToggle({ className }: { className?: string }) {
  const { theme, resolvedTheme, setTheme } = useTheme();
  const isDark = (resolvedTheme ?? theme) === "dark";
  return (
    <button
      type="button"
      className={cn(
        "flex h-9 w-9 items-center justify-center rounded-md text-muted-foreground transition-colors hover:bg-accent hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/60 max-sm:h-11 max-sm:w-11",
        className,
      )}
      onClick={() => setTheme(isDark ? "light" : "dark")}
      aria-label="Toggle theme"
      aria-pressed={isDark}
    >
      <Sun className="h-4 w-4 dark:hidden" aria-hidden="true" focusable="false" />
      <Moon className="hidden h-4 w-4 dark:block" aria-hidden="true" focusable="false" />
    </button>
  );
}
