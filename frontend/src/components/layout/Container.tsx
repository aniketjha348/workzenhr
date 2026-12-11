import type { HTMLAttributes, ReactNode } from "react";
import { cn } from "@/shared/utils/cn";

// ---------- Container ----------
//
// Centered page-width wrapper. `workspace` (the default) is pixel-equivalent
// to the shell content width both app shells already use
// (`mx-auto w-full max-w-[1600px]` in TenantApp / PlatformApp), so adopting
// it later in a shell is a no-visual-change swap. The smaller sizes match
// the widths the auth/marketing surfaces hand-roll today (max-w-2xl/3xl/5xl/
// 6xl); `full` opts out of any cap. Horizontal padding is responsive
// (px-4 sm:px-6 lg:px-8, the marketing-shell pattern) and can be dropped
// with padded={false} when a parent already supplies it; vertical spacing
// stays the caller's (Section / space-y), never baked in here.

const SIZE_CLASSES = {
  sm: "max-w-2xl",
  md: "max-w-3xl",
  lg: "max-w-5xl",
  xl: "max-w-6xl",
  workspace: "max-w-[1600px]",
  full: "max-w-none",
} as const;

export type ContainerSize = keyof typeof SIZE_CLASSES;

export function Container({
  size = "workspace",
  padded = true,
  className,
  children,
  ...rest
}: {
  size?: ContainerSize;
  padded?: boolean;
  className?: string;
  children?: ReactNode;
} & HTMLAttributes<HTMLDivElement>) {
  return (
    <div
      {...rest}
      className={cn("mx-auto w-full", SIZE_CLASSES[size], padded && "px-4 sm:px-6 lg:px-8", className)}
    >
      {children}
    </div>
  );
}
