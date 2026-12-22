import * as React from "react"
import { Slot } from "@radix-ui/react-slot"
import { cva, type VariantProps } from "class-variance-authority"
import { Loader2 } from "lucide-react"

import { cn } from "@/shared/utils/cn"

const buttonVariants = cva(
  "inline-flex cursor-pointer items-center justify-center gap-2 whitespace-nowrap rounded-lg text-compact font-medium transition-[color,background-color,border-color,box-shadow,opacity,transform] duration-(--motion-duration-fast) active:scale-[0.98] motion-reduce:active:scale-100 disabled:pointer-events-none disabled:opacity-50 max-sm:min-h-11 [&_svg]:pointer-events-none [&_svg:not([class*='size-'])]:size-4 shrink-0 [&_svg]:shrink-0 outline-none focus-visible:border-ring focus-visible:ring-ring/50 focus-visible:ring-[3px] aria-invalid:ring-danger/20 dark:aria-invalid:ring-danger/40 aria-invalid:border-danger",
  {
    variants: {
      variant: {
        default:
          "bg-primary text-primary-foreground shadow-xs hover:bg-primary/90",
        destructive:
          "bg-danger text-danger-foreground shadow-xs hover:bg-danger/90 focus-visible:ring-danger/25",
        outline:
          "border border-border bg-card shadow-xs hover:border-primary/40 hover:bg-accent hover:text-accent-foreground dark:border-input dark:hover:bg-input/50",
        secondary:
          "bg-secondary text-secondary-foreground shadow-xs hover:bg-secondary/80",
        ghost:
          "hover:bg-accent hover:text-accent-foreground dark:hover:bg-accent/50",
        link: "text-primary-strong underline-offset-4 hover:underline",
      },
      size: {
        default: "h-9 px-3.5 py-1.5 has-[>svg]:px-3",
        sm: "h-7.5 rounded-md gap-1.5 px-2.5 text-xs has-[>svg]:px-2",
        lg: "h-10.5 rounded-lg px-5 text-sm has-[>svg]:px-4",
        icon: "size-8.5 rounded-lg max-sm:size-11",
      },
    },
    defaultVariants: {
      variant: "default",
      size: "default",
    },
  }
)

function Button({
  className,
  variant,
  size,
  asChild = false,
  loading = false,
  disabled,
  type,
  children,
  "aria-busy": ariaBusy,
  ...props
}: React.ComponentProps<"button"> &
  VariantProps<typeof buttonVariants> & {
    asChild?: boolean
    /**
     * Async loading state: disables the button, sets `aria-busy`, and shows
     * a centred spinner without changing the button's width (the label stays
     * in layout, visually hidden). Composes with `asChild={false}` only —
     * with `asChild` + `loading` a real <button> is rendered instead of the
     * Slot child (keeping only the child's content), because a link cannot
     * carry disabled/aria-busy semantics.
     */
    loading?: boolean
  }) {
  const Comp = asChild && !loading ? Slot : "button"

  // With asChild + loading we render a real <button> instead of the Slot
  // child (see above), so drop the interactive child element itself and
  // keep only its content — nesting the link/button inside this disabled
  // control would leave a focusable, interactive descendant behind.
  const loadingContent =
    asChild && React.isValidElement(children)
      ? (children.props as { children?: React.ReactNode }).children
      : children

  return (
    <Comp
      data-slot="button"
      type={Comp === "button" ? (type ?? "button") : type}
      data-loading={loading || undefined}
      className={cn(
        buttonVariants({ variant, size, className }),
        loading && "relative"
      )}
      {...props}
      disabled={disabled || loading || undefined}
      aria-busy={loading ? true : ariaBusy}
    >
      {loading ? (
        <>
          {/* Absolutely-positioned wrapper (not a direct <svg> child) so the
              spinner neither widens the button nor trips the size variants'
              has-[>svg] padding rules. */}
          <span
            aria-hidden="true"
            className="pointer-events-none absolute inset-0 grid place-items-center"
          >
            <Loader2 className="size-4 animate-spin" />
          </span>
          <span className="sr-only">Loading…</span>
          {/* Layout copy: reserves the label's width while visually hidden.
              visibility:hidden also removes it from the accessible name, so
              it is aria-hidden explicitly and repeated for AT below. */}
          <span aria-hidden="true" className="invisible">
            {loadingContent}
          </span>
          {/* Accessible copy of the label, after "Loading…", so the
              button's accessible name stays e.g. "Loading… Save" instead of
              collapsing to just "Loading…". */}
          <span className="sr-only">{loadingContent}</span>
        </>
      ) : (
        children
      )}
    </Comp>
  )
}

export { Button, buttonVariants }
