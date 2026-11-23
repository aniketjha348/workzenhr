"use client"

import * as React from "react"
import * as CollapsiblePrimitive from "@radix-ui/react-collapsible"

const CollapsibleRoot = CollapsiblePrimitive.Root as React.ComponentType<React.ComponentProps<typeof CollapsiblePrimitive.Root>>
const CollapsibleTriggerPrimitive = CollapsiblePrimitive.CollapsibleTrigger as React.ComponentType<React.ComponentProps<typeof CollapsiblePrimitive.CollapsibleTrigger>>
const CollapsibleContentPrimitive = CollapsiblePrimitive.CollapsibleContent as React.ComponentType<React.ComponentProps<typeof CollapsiblePrimitive.CollapsibleContent>>

function Collapsible({
  ...props
}: React.ComponentProps<typeof CollapsiblePrimitive.Root>) {
  return <CollapsibleRoot data-slot="collapsible" {...props} />
}

function CollapsibleTrigger({
  ...props
}: React.ComponentProps<typeof CollapsiblePrimitive.CollapsibleTrigger>) {
  return (
    <CollapsibleTriggerPrimitive
      data-slot="collapsible-trigger"
      {...props}
    />
  )
}

function CollapsibleContent({
  ...props
}: React.ComponentProps<typeof CollapsiblePrimitive.CollapsibleContent>) {
  return (
    <CollapsibleContentPrimitive
      data-slot="collapsible-content"
      {...props}
    />
  )
}

export { Collapsible, CollapsibleTrigger, CollapsibleContent }
