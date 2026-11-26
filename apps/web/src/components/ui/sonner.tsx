"use client"

import { Toaster as Sonner, ToasterProps } from "sonner"

const Toaster = ({ theme = "light", mobileOffset, toastOptions, style, ...props }: ToasterProps) => {
  return (
    <Sonner
      theme={theme}
      mobileOffset={mobileOffset ?? { bottom: "16px", left: "16px", right: "16px" }}
      className="toaster group"
      toastOptions={{
        ...toastOptions,
        classNames: {
          ...toastOptions?.classNames,
          toast: [
            "max-w-[calc(100vw-2rem)]",
            toastOptions?.classNames?.toast,
          ]
            .filter(Boolean)
            .join(" "),
        },
      }}
      style={
        {
          "--normal-bg": "var(--popover)",
          "--normal-text": "var(--popover-foreground)",
          "--normal-border": "var(--border)",
          "--width": "min(356px, calc(100vw - 2rem))",
          ...style,
        } as React.CSSProperties
      }
      {...props}
    />
  )
}

export { Toaster }
