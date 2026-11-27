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
          "--success-bg": "var(--status-success-subtle)",
          "--success-text": "var(--status-success)",
          "--success-border": "var(--status-success)",
          "--info-bg": "var(--status-info-subtle)",
          "--info-text": "var(--status-info)",
          "--info-border": "var(--status-info)",
          "--warning-bg": "var(--status-warning-subtle)",
          "--warning-text": "var(--status-warning)",
          "--warning-border": "var(--status-warning)",
          "--error-bg": "var(--status-danger-subtle)",
          "--error-text": "var(--status-danger)",
          "--error-border": "var(--status-danger)",
          "--width": "min(356px, calc(100vw - 2rem))",
          ...style,
        } as React.CSSProperties
      }
      {...props}
    />
  )
}

export { Toaster }
