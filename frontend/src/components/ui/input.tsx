import * as React from "react"

import { cn } from "@/shared/utils/cn"

function Input({ className, type, ...props }: React.ComponentProps<"input">) {
  return (
    <input
      type={type}
      data-slot="input"
      className={cn(
        "file:text-foreground placeholder:text-muted-foreground selection:bg-primary selection:text-primary-foreground bg-card dark:bg-input/30 border-border flex h-9 w-full min-w-0 rounded-lg border px-3 py-1.5 text-base shadow-xs transition-[color,box-shadow,border-color,background-color] duration-150 outline-none file:inline-flex file:h-6 file:border-0 file:bg-transparent file:text-xs file:font-medium hover:border-muted-foreground/50 disabled:pointer-events-none disabled:cursor-not-allowed disabled:border-input disabled:bg-muted/60 disabled:opacity-50 max-sm:min-h-11 sm:text-sm md:text-compact",
        "focus-visible:border-ring focus-visible:bg-background focus-visible:ring-ring/50 focus-visible:ring-[3px]",
        "aria-invalid:ring-destructive/20 dark:aria-invalid:ring-destructive/40 aria-invalid:border-destructive",
        className
      )}
      {...props}
    />
  )
}

export { Input }
