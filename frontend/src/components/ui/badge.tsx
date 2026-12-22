import * as React from "react"
import { Slot } from "@radix-ui/react-slot"
import { cva, type VariantProps } from "class-variance-authority"

import { cn } from "@/shared/utils/cn"

const badgeVariants = cva(
  "inline-flex items-center justify-center rounded-full border px-1.5 py-0 text-[10px] leading-4 font-medium w-fit whitespace-nowrap shrink-0 [&>svg]:size-2.5 gap-0.5 [&>svg]:pointer-events-none focus-visible:border-ring focus-visible:ring-ring/50 focus-visible:ring-[3px] aria-invalid:ring-destructive/20 dark:aria-invalid:ring-destructive/40 aria-invalid:border-destructive transition-[color,box-shadow] overflow-hidden",
  {
    variants: {
      variant: {
        default:
          "border-transparent bg-primary text-primary-foreground [a&]:hover:bg-primary/90",
        secondary:
          "border-transparent bg-secondary text-secondary-foreground [a&]:hover:bg-secondary/90",
        destructive:
          "border-transparent bg-danger text-danger-foreground [a&]:hover:bg-danger/90 focus-visible:ring-danger/20",
        outline:
          "text-foreground [a&]:hover:bg-accent [a&]:hover:text-accent-foreground",
        /* Status variants — semantic, theme- and brand-aware. */
        success:
          "border-success/25 bg-success-subtle text-success [a&]:hover:bg-success-subtle",
        warning:
          "border-warning/30 bg-warning-subtle text-warning-foreground dark:text-warning [a&]:hover:bg-warning-subtle",
        info: "border-info/25 bg-info-subtle text-info [a&]:hover:bg-info-subtle",
        danger:
          "border-danger/25 bg-danger-subtle text-danger [a&]:hover:bg-danger-subtle",
        neutral:
          "border-border bg-neutral-subtle text-muted-foreground [a&]:hover:bg-neutral-subtle",
      },
    },
    defaultVariants: {
      variant: "default",
    },
  }
)

function Badge({
  className,
  variant,
  asChild = false,
  ...props
}: React.ComponentProps<"span"> &
  VariantProps<typeof badgeVariants> & { asChild?: boolean }) {
  const Comp = asChild ? Slot : "span"

  return (
    <Comp
      data-slot="badge"
      className={cn(badgeVariants({ variant }), className)}
      {...props}
    />
  )
}

export { Badge, badgeVariants }
