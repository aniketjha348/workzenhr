import { Reveal } from "@/components/hrms/primitives"
import { cn } from "@/lib/utils"

export function SectionHeading({
  eyebrow,
  title,
  description,
  align = "left",
  className,
  id,
}: {
  eyebrow?: string
  title: string
  description?: string
  align?: "center" | "left"
  className?: string
  id?: string
}) {
  return (
    <Reveal className={cn("max-w-2xl", align === "center" ? "mx-auto text-center" : "text-left", className)}>
      {eyebrow && (
        <p className="mb-2 text-xs font-semibold uppercase tracking-wider text-emerald-800">{eyebrow}</p>
      )}
      {id ? (
        <h1 id={id} className="text-balance text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">
          {title}
        </h1>
      ) : (
        <h2 className="text-balance text-3xl font-semibold tracking-tight text-stone-900 sm:text-4xl">
          {title}
        </h2>
      )}
      {description && (
        <p className="mt-3 text-pretty text-base leading-relaxed text-stone-600">
          {description}
        </p>
      )}
    </Reveal>
  )
}
