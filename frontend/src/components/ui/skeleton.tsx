import { cn } from "@/shared/utils/cn"

function Skeleton({ className, ...props }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="skeleton"
      aria-hidden="true"
      className={cn("bg-muted animate-pulse motion-reduce:animate-none rounded-lg", className)}
      {...props}
    />
  )
}

export { Skeleton }
