"use client"

import * as React from "react"
import * as ProgressPrimitive from "@radix-ui/react-progress"

import { cn } from "@/shared/utils/cn"

function Progress({
  className,
  value,
  max = 100,
  ...props
}: React.ComponentProps<typeof ProgressPrimitive.Root>) {
  const safeMax = typeof max === "number" && Number.isFinite(max) && max > 0 ? max : 100
  const pct =
    value == null || !Number.isFinite(value)
      ? 0
      : Math.min(100, Math.max(0, (value / safeMax) * 100))
  return (
    <ProgressPrimitive.Root
      data-slot="progress"
      className={cn(
        "bg-primary/20 relative h-2 w-full overflow-hidden rounded-full",
        className
      )}
      value={value ?? null}
      max={safeMax}
      {...props}
    >
      <ProgressPrimitive.Indicator
        data-slot="progress-indicator"
        className="bg-primary h-full w-full flex-1 transition-transform duration-300 ease-out"
        style={{ transform: `translateX(${100 - pct === 0 ? 0 : -(100 - pct)}%)` }}
      />
    </ProgressPrimitive.Root>
  )
}

export { Progress }
