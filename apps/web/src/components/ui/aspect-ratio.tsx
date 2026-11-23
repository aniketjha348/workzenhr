"use client"

import * as React from "react"
import * as AspectRatioPrimitive from "@radix-ui/react-aspect-ratio"

const AspectRatioRoot = AspectRatioPrimitive.Root as React.ComponentType<React.ComponentProps<typeof AspectRatioPrimitive.Root>>

function AspectRatio({
  ...props
}: React.ComponentProps<typeof AspectRatioPrimitive.Root>) {
  return <AspectRatioRoot data-slot="aspect-ratio" {...props} />
}

export { AspectRatio }
