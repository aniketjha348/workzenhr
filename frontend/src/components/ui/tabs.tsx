"use client"

import * as React from "react"
import * as TabsPrimitive from "@radix-ui/react-tabs"

import {
  TAB_BAR_CLASS,
  TAB_TRIGGER_BASE_CLASS,
  TAB_TRIGGER_INACTIVE_CLASS,
} from "@/components/shared/tab-styles"
import { cn } from "@/shared/utils/cn"

// Page-level tabs use one underline pattern across the app (matching
// SegmentedTabs): a full-width bottom rule with a primary underline on the
// active trigger. Lists scroll horizontally on narrow screens with a faded
// right edge so more tabs are discoverable.
function Tabs({
  className,
  ...props
}: React.ComponentProps<typeof TabsPrimitive.Root>) {
  return (
    <TabsPrimitive.Root
      data-slot="tabs"
      className={cn("flex flex-col", className)}
      {...props}
    />
  )
}

function TabsList({
  className,
  ...props
}: React.ComponentProps<typeof TabsPrimitive.List>) {
  return (
    <TabsPrimitive.List
      data-slot="tabs-list"
      className={cn(TAB_BAR_CLASS, className)}
      {...props}
    />
  )
}

function TabsTrigger({
  className,
  ...props
}: React.ComponentProps<typeof TabsPrimitive.Trigger>) {
  return (
    <TabsPrimitive.Trigger
      data-slot="tabs-trigger"
      className={cn(
        TAB_TRIGGER_BASE_CLASS,
        TAB_TRIGGER_INACTIVE_CLASS,
        "disabled:pointer-events-none disabled:opacity-50 data-[state=active]:border-primary data-[state=active]:bg-transparent data-[state=active]:text-foreground [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4",
        className
      )}
      {...props}
    />
  )
}

function TabsContent({
  className,
  ...props
}: React.ComponentProps<typeof TabsPrimitive.Content>) {
  return (
    <TabsPrimitive.Content
      data-slot="tabs-content"
      className={cn(
        "mt-4 flex-1 rounded-md outline-hidden focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring/50",
        className
      )}
      {...props}
    />
  )
}

export { Tabs, TabsList, TabsTrigger, TabsContent }
