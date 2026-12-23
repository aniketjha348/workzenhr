"use client"

import * as React from "react"
import { CheckIcon, MinusIcon } from "lucide-react"

import { cn } from "@/shared/utils/cn"

export interface CheckboxProps
  extends Omit<React.ComponentProps<"input">, "type"> {
  onCheckedChange?: (checked: boolean) => void
  /** Mixed state for "some, not all" selections (e.g. table select-all). */
  indeterminate?: boolean
}

function Checkbox({
  className,
  checked,
  defaultChecked,
  onChange,
  onCheckedChange,
  indeterminate = false,
  disabled,
  ...props
}: CheckboxProps) {
  const inputRef = React.useRef<HTMLInputElement>(null)
  // `indeterminate` is a DOM property, not an attribute React can render.
  React.useEffect(() => {
    if (inputRef.current) inputRef.current.indeterminate = indeterminate
  }, [indeterminate])
  return (
    <span className="relative inline-flex shrink-0 items-center justify-center">
      <input
        ref={inputRef}
        type="checkbox"
        data-slot="checkbox"
        data-indeterminate={indeterminate || undefined}
        checked={checked}
        defaultChecked={defaultChecked}
        disabled={disabled}
        onChange={(event) => {
          onChange?.(event)
          onCheckedChange?.(event.target.checked)
        }}
        className={cn(
          "peer border-input bg-card dark:bg-input/30 checked:border-primary checked:bg-primary data-[indeterminate=true]:border-primary data-[indeterminate=true]:bg-primary focus-visible:border-ring focus-visible:ring-ring/50 aria-invalid:ring-destructive/20 dark:aria-invalid:ring-destructive/40 aria-invalid:border-destructive size-4 shrink-0 appearance-none rounded-[4px] border shadow-xs transition-[color,background-color,border-color,box-shadow] outline-none focus-visible:ring-[3px] disabled:cursor-not-allowed disabled:opacity-50 max-sm:after:absolute max-sm:after:-inset-3.5",
          className
        )}
        {...props}
      />
      {indeterminate ? (
        <MinusIcon
          aria-hidden="true"
          strokeWidth={3}
          className="text-primary-foreground pointer-events-none absolute size-3"
        />
      ) : (
        <CheckIcon
          aria-hidden="true"
          strokeWidth={3}
          className="text-primary-foreground pointer-events-none absolute size-3 opacity-0 transition-opacity peer-checked:opacity-100"
        />
      )}
    </span>
  )
}

export { Checkbox }
