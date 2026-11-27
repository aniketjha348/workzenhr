"use client"
// Panel - the single surface recipe for product cards and sections.
// One radius, border and background for every operational surface; callers
// add only padding, layout and interaction classes.
import type { ElementType, ComponentPropsWithRef } from "react"
import { cn } from "@/lib/utils"

type PanelProps<T extends ElementType = "div"> = {
  as?: T
} & ComponentPropsWithRef<T>

export function Panel<T extends ElementType = "div">({ as, className, ...props }: PanelProps<T>) {
  const Tag = as || "div"
  return (
    <Tag
      data-slot="panel"
      className={cn("rounded-lg border border-stone-200 bg-white", className as string)}
      {...props}
    />
  )
}
