import * as SecureStore from "expo-secure-store"

const SESSION_KEY = "workzen.session.v1"

export interface StoredSession {
  session: {
    token: string
    user: { id: string; name: string; email: string; role: string; employeeId?: string }
    tenant: { id: string; name: string; slug: string }
  }
  baseUrl: string
  workspace: string
}

export async function saveSession(value: StoredSession): Promise<void> {
  await SecureStore.setItemAsync(SESSION_KEY, JSON.stringify(value), { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY })
}

export async function loadSession(): Promise<StoredSession | null> {
  const raw = await SecureStore.getItemAsync(SESSION_KEY, { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY })
  if (!raw) return null
  try {
    return JSON.parse(raw) as StoredSession
  } catch {
    await SecureStore.deleteItemAsync(SESSION_KEY)
    return null
  }
}

export async function clearSession(): Promise<void> {
  await SecureStore.deleteItemAsync(SESSION_KEY)
}
