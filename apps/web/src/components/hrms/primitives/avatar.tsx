"use client"
// Employee avatar — moved from primitives.tsx.
import { avatarColor, initials } from "@/lib/client/format"
import { cn } from "@/lib/utils"

export function EmployeeAvatar({ name, id, size = "md", label }: { name: string; id?: string; size?: "sm" | "md" | "lg"; label?: string }) {
  const sizes = { sm: "h-7 w-7 text-[10px]", md: "h-9 w-9 text-xs", lg: "h-12 w-12 text-sm" }
  return (
    <span
      role={label ? "img" : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
      className={cn("flex shrink-0 items-center justify-center rounded-full font-medium text-white", sizes[size], avatarColor(id || name))}
    >
      {initials(name) || "?"}
    </span>
  )
}
