import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "WorkZen HR — HRMS Software in India",
    lang: "en-IN",
    dir: "ltr",
    short_name: "WorkZen",
    // Android/Chrome honour display_override when it lists standalone; older
    // Chromium ignores the key entirely and falls back to `display`.
    display_override: ["standalone", "minimal-ui", "browser"],
    description:
      "Cloud HRMS software in India: employee records, attendance, leave, payroll with PF, ESI, PT & TDS, recruitment and performance in one secure workspace.",
    id: "/",
    start_url: "/",
    scope: "/",
    display: "standalone",
    background_color: "#f8fafc",
    theme_color: "#2563eb",
    icons: [
      { src: "/icon-192.png", sizes: "192x192", type: "image/png", purpose: "any" },
      { src: "/icon-512.png", sizes: "512x512", type: "image/png", purpose: "any" },
      { src: "/maskable-512.png", sizes: "512x512", type: "image/png", purpose: "maskable" },
    ],
  };
}
