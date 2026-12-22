import * as React from "react"

import { cn } from "@/shared/utils/cn"

function Textarea({ className, ...props }: React.ComponentProps<"textarea">) {
  return (
    <textarea
      data-slot="textarea"
      className={cn(
        "border-border placeholder:text-muted-foreground hover:border-muted-foreground/50 focus-visible:border-ring focus-visible:bg-background focus-visible:ring-ring/50 aria-invalid:ring-destructive/20 dark:aria-invalid:ring-destructive/40 aria-invalid:border-destructive bg-card dark:bg-input/30 flex field-sizing-content min-h-18 w-full rounded-lg border px-3 py-2 text-base shadow-xs transition-[color,box-shadow,border-color,background-color] outline-none focus-visible:ring-[3px] disabled:cursor-not-allowed disabled:border-input disabled:bg-muted/60 disabled:opacity-50 sm:text-sm md:text-compact",
        className
      )}
      {...props}
    />
  )
}

export { Textarea }
