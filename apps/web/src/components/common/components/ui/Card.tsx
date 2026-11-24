import React from "react";
import { cn } from "../../utils/cn";

export interface CardProps extends React.HTMLAttributes<HTMLDivElement> {
  variant?: "default" | "outlined" | "muted";
  padding?: "none" | "sm" | "md" | "lg";
  hover?: boolean;
}

const variants: Record<string, string> = {
  default: "bg-white border border-stone-200",
  outlined: "bg-transparent border border-stone-300",
  muted: "bg-stone-50 border border-stone-200",
};

const paddings: Record<string, string> = {
  none: "",
  sm: "p-3",
  md: "p-5",
  lg: "p-7",
};

export function Card({ variant = "default", padding = "md", hover, className, ...props }: CardProps) {
  return (
    <div
      className={cn(
        "rounded-lg shadow-none",
        variants[variant],
        paddings[padding],
        hover && "transition-colors hover:border-emerald-300",
        className
      )}
      {...props}
    />
  );
}

export function CardHeader({ className, ...props }: React.HTMLAttributes<HTMLDivElement>) {
  return <div className={cn("mb-4", className)} {...props} />;
}

export function CardTitle({ className, ...props }: React.HTMLAttributes<HTMLHeadingElement>) {
  return <h3 className={cn("text-base font-semibold text-stone-900", className)} {...props} />;
}

export function CardDescription({ className, ...props }: React.HTMLAttributes<HTMLParagraphElement>) {
  return <p className={cn("mt-1 text-sm text-stone-500", className)} {...props} />;
}

export function CardContent({ className, ...props }: React.HTMLAttributes<HTMLDivElement>) {
  return <div className={cn(className)} {...props} />;
}

export function CardFooter({ className, ...props }: React.HTMLAttributes<HTMLDivElement>) {
  return <div className={cn("mt-4 border-t border-stone-100 pt-4", className)} {...props} />;
}
