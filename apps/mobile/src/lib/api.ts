// ==============================================================================
// WorkZen HR Mobile - Typed API Client
// Connects to WorkZen Next.js backend with multi-tenant subdomain resolution
// ==============================================================================

export interface SessionUser {
  id: string
  name: string
  email: string
  phone?: string
  role: string
  employeeId?: string
}

export interface SessionTenant {
  id: string
  name: string
  slug: string
}

export interface AuthSession {
  token: string
  user: SessionUser
  tenant: SessionTenant
}

import { Platform } from "react-native"

// Default base URL:
// For iOS Simulator: http://localhost:3000
// For Android Emulator: http://10.0.2.2:3000
// For Physical Device: Use LAN IP (e.g. http://192.168.1.100:3000) or production domain
// Base URL is the API origin; every endpoint below already includes /api/v1.
const DEV_DEFAULT_URL = Platform.OS === "android" ? "http://10.0.2.2:3000" : "http://localhost:3000"
export let API_BASE_URL = (process.env.EXPO_PUBLIC_API_URL || (__DEV__ ? DEV_DEFAULT_URL : "https://workzenhr.in")).replace(/\/+$/, "")
const ROOT_DOMAIN = (process.env.EXPO_PUBLIC_ROOT_DOMAIN || "workzenhr.in").replace(/^https?:\/\//, "").replace(/\/+$/, "")

let currentToken: string | null = null
let currentWorkspace = ""
let unauthorizedHandler: (() => void) | null = null

export function setOnUnauthorized(handler: (() => void) | null) {
  unauthorizedHandler = handler
}

export function setApiConfig(baseUrl: string = API_BASE_URL, workspace: string = currentWorkspace) {
  API_BASE_URL = baseUrl.replace(/\/+$/, "")
  if (!__DEV__ && !API_BASE_URL.startsWith("https://")) throw new Error("Production API URL must use HTTPS")
  currentWorkspace = workspace.toLowerCase().trim()
}

export function getApiWorkspace() {
  return currentWorkspace
}

export function setAuthToken(token: string | null) {
  currentToken = token
}

async function request<T>(endpoint: string, options: RequestInit = {}): Promise<T> {
  const url = `${API_BASE_URL}${endpoint.startsWith("/") ? endpoint : `/${endpoint}`}`
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    Accept: "application/json",
    ...(currentWorkspace ? { "x-workzenhr-host": `${currentWorkspace}.${ROOT_DOMAIN}` } : {}),
    // Tells the backend this is a native client: auth responses include the
    // session token in the body (RN fetch does not persist httpOnly cookies).
    "x-workzen-client": "mobile",
    ...(options.headers as Record<string, string>),
  }

  if (currentToken) {
    headers["Authorization"] = `Bearer ${currentToken}`
  }

  const controller = new AbortController()
  const timeout = setTimeout(() => controller.abort(), 15000)
  try {
    const res = await fetch(url, { ...options, headers, signal: options.signal ?? controller.signal })
    const text = await res.text()
    let json: Record<string, unknown> = {}
    if (text) {
      try {
        json = JSON.parse(text) as Record<string, unknown>
      } catch {
        if (!res.ok) throw new Error(`Request failed with status ${res.status}`)
      }
    }

    if (res.status === 401 && currentToken) {
      unauthorizedHandler?.()
    }

    if (!res.ok) {
      const msg = (typeof json.error === "string" && json.error) || (typeof json.message === "string" && json.message) || `Request failed with status ${res.status}`
      throw new Error(msg)
    }

    return json as T
  } catch (err) {
    if (err instanceof Error && err.name === "AbortError") {
      throw new Error("Request timed out. Please check your connection and try again.")
    }
    throw err
  } finally {
    clearTimeout(timeout)
  }
}

// ---------------- API Methods ----------------

export const api = {
  // 1. OTP Authentication — the identifier alone decides the channel
  // (email → email OTP, phone → SMS OTP); the server auto-detects it.
  sendOtp: async (identifier: string, workspace: string = currentWorkspace) => {
    return request<{ ok: boolean; message: string; channel: "email" | "sms"; destination: string; simulatedOtp?: string }>("/api/v1/auth/otp/send", {
      method: "POST",
      body: JSON.stringify({ identifier, workspace }),
    })
  },

  verifyOtp: async (identifier: string, code: string, workspace: string = currentWorkspace) => {
    const res = await request<{
      ok: boolean
      user: SessionUser
      tenant: SessionTenant
      token?: string
      redirect?: string
    }>("/api/v1/auth/otp/verify", {
      method: "POST",
      body: JSON.stringify({ identifier, code, workspace }),
    })
    if (res.token) {
      setAuthToken(res.token)
    }
    return res
  },

  // 2. Password Login
  loginPassword: async (email: string, password: string, workspace: string = currentWorkspace) => {
    const res = await request<{
      user: SessionUser
      tenant: SessionTenant
      redirect: string
      token?: string
    }>("/api/v1/auth/login", {
      method: "POST",
      body: JSON.stringify({ email, password, workspace, mode: "tenant" }),
    })
    if (res.token) {
      setAuthToken(res.token)
    }
    return res
  },

  // 3. ESS Dashboard Data
  getEssDashboard: async () => {
    return request<{
      employee: any
      todayAttendance: any
      attendanceThisMonth: { present: number; absent: number; leave: number; late: number }
      balances: Array<{ id: string; leaveTypeId?: string; leaveType: { id?: string; name: string; code: string }; entitled: number; used: number }>
      leaveRequests: Array<{ id: string; startDate: string; endDate: string; status: string; reason?: string; leaveType: { name: string } }>
      payslips: Array<{ id: string; month: number; year: number; netPay: number; generatedAt: string; payrollRun: { period: string } }>
      announcements: Array<{ id: string; title: string; content: string; createdAt: string }>
      upcomingHolidays: Array<{ id: string; name: string; date: string }>
    }>("/api/v1/tenant/ess")
  },

  // 4. Punch Attendance (Mobile GPS + Geofence)
  punchAttendance: async (params: {
    action: "check-in" | "check-out"
    method?: "MOBILE_GPS" | "WEB" | "BIOMETRIC"
    latitude?: number
    longitude?: number
    accuracy?: number
    address?: string
    note?: string
  }) => {
    return request<{ ok: boolean; message: string; record: any }>("/api/v1/tenant/attendance/check-in", {
      method: "POST",
      body: JSON.stringify({
        action: params.action,
        method: params.method || "MOBILE_GPS",
        latitude: params.latitude,
        longitude: params.longitude,
        accuracy: params.accuracy,
        address: params.address,
        note: params.note,
      }),
    })
  },

  // 5. Apply Leave
  applyLeave: async (params: { leaveTypeId: string; startDate: string; endDate: string; reason: string }) => {
    return request<{ ok: boolean; message: string }>("/api/v1/tenant/leave-requests", {
      method: "POST",
      body: JSON.stringify(params),
    })
  },

  // 6. Logout
  logout: async () => {
    try {
      await request("/api/v1/auth/logout", { method: "POST" })
    } finally {
      setAuthToken(null)
    }
  },
}
