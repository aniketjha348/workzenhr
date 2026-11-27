"use client"
// Right-side detail drawer built on vaul (already a project dependency).
// Used for simple record inspection where the list must stay visible.
// Complex workflows keep their dedicated full page.
import * as React from "react"
import { Drawer as DrawerPrimitive } from "vaul"
import { XIcon } from "lucide-react"
import { cn } from "@/lib/utils"

function Drawer(props: React.ComponentProps<typeof DrawerPrimitive.Root>) {
  return <DrawerPrimitive.Root shouldScaleBackground={false} {...props} />
}

function DrawerContent({
  className,
  children,
  title,
  description,
  showCloseButton = true,
  ...props
}: React.ComponentProps<typeof DrawerPrimitive.Content> & {
  title: string
  description?: string
  showCloseButton?: boolean
}) {
  const titleId = React.useId()
  const descriptionId = React.useId()
  return (
    <DrawerPrimitive.Portal>
      <DrawerPrimitive.Overlay className="fixed inset-0 z-50 bg-black/40 data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0" />
      <DrawerPrimitive.Content
        dir="ltr"
        data-slot="drawer-content"
        aria-labelledby={titleId}
        aria-describedby={description ? descriptionId : undefined}
        className={cn(
          "fixed inset-y-0 right-0 z-50 flex h-full w-full max-w-[460px] flex-col border-l border-border bg-card shadow-xl outline-none",
          "data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:slide-out-to-right data-[state=open]:slide-in-from-right duration-300",
          className,
        )}
        {...props}
      >
        <div className="flex items-start justify-between gap-4 border-b border-border px-5 py-4">
          <div className="min-w-0">
            <h2 id={titleId} className="text-sm font-semibold tracking-tight text-foreground">{title}</h2>
            {description && <p id={descriptionId} className="mt-0.5 text-xs text-muted-foreground">{description}</p>}
          </div>
          {showCloseButton && (
            <DrawerPrimitive.Close className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md text-muted-foreground transition-colors hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" aria-label="Close drawer">
              <XIcon className="h-4 w-4" aria-hidden />
            </DrawerPrimitive.Close>
          )}
        </div>
        <div className="custom-scrollbar min-h-0 flex-1 overflow-y-auto px-5 py-4">{children}</div>
      </DrawerPrimitive.Content>
    </DrawerPrimitive.Portal>
  )
}

function DrawerClose(props: React.ComponentProps<typeof DrawerPrimitive.Close>) {
  return <DrawerPrimitive.Close {...props} />
}

export { Drawer, DrawerContent, DrawerClose }
