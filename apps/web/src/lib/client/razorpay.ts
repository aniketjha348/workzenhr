// Razorpay checkout.js loader — injected once, only when a real (non-mock)
// checkout is started. Mock orders never load external scripts.
declare global {
  interface Window { Razorpay?: new (options: Record<string, unknown>) => { open: () => void } }
}

let loading: Promise<NonNullable<Window["Razorpay"]>> | null = null

export function loadRazorpay(): Promise<NonNullable<Window["Razorpay"]>> {
  if (typeof window === "undefined") return Promise.reject(new Error("Checkout is browser-only"))
  if (window.Razorpay) return Promise.resolve(window.Razorpay)
  if (!loading) {
    loading = new Promise((resolve, reject) => {
      const s = document.createElement("script")
      s.src = "https://checkout.razorpay.com/v1/checkout.js"
      s.async = true
      s.onload = () => {
        if (window.Razorpay) resolve(window.Razorpay)
        else { loading = null; reject(new Error("Razorpay checkout unavailable")) }
      }
      s.onerror = () => { loading = null; reject(new Error("Could not load Razorpay checkout. Check your connection and retry.")) }
      document.body.appendChild(s)
    })
  }
  return loading
}
