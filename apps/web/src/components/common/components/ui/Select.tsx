import React from "react";
import { cn } from "../../utils/cn";

export type SelectProps = React.SelectHTMLAttributes<HTMLSelectElement>;

export const Select = React.forwardRef<HTMLSelectElement, SelectProps>(function Select(
  { className, children, ...props },
  ref
) {
  return (
    <select
      ref={ref}
      className={cn(
        "h-9 w-full rounded-md border border-stone-200 bg-white px-3 text-sm text-stone-900",
        "focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600",
        "disabled:cursor-not-allowed disabled:opacity-50",
        className
      )}
      {...props}
    >
      {children}
    </select>
  );
});
