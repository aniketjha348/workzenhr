import type { MetadataRoute } from "next"

export default function robots(): MetadataRoute.Robots {
  return {
    rules: [
      {
        userAgent: "*",
        allow: "/",
        disallow: ["/api/", "/admin", "/login", "/signup", "/finder"],
      },
    ],
    sitemap: "https://workzenhr.in/sitemap.xml",
    host: "https://workzenhr.in",
  }
}
