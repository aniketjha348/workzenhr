export function scrollToSection(id: string) {
  if (typeof window === "undefined") return
  const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches
  document.getElementById(id)?.scrollIntoView({
    behavior: reduceMotion ? "auto" : "smooth",
    block: "start",
  })
}
