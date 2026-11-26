import React, { useState, useEffect } from "react"
import {
  StyleSheet,
  View,
  Text,
  TouchableOpacity,
  SafeAreaView,
  StatusBar,
  Platform,
  ActivityIndicator,
  Alert,
} from "react-native"
import { api, AuthSession, API_BASE_URL, getApiWorkspace, setApiConfig, setAuthToken, setOnUnauthorized } from "./src/lib/api"
import { clearSession, loadSession, saveSession, type StoredSession } from "./src/lib/session-storage"
import { LoginScreen } from "./src/screens/LoginScreen"
import { HomeScreen } from "./src/screens/HomeScreen"
import { AttendanceScreen } from "./src/screens/AttendanceScreen"
import { LeavesScreen } from "./src/screens/LeavesScreen"
import { PayslipsScreen } from "./src/screens/PayslipsScreen"
import { ProfileScreen } from "./src/screens/ProfileScreen"
import {
  Home,
  Clock,
  Calendar,
  Wallet,
  User,
} from "lucide-react-native"

type Tab = "home" | "attendance" | "leaves" | "payslips" | "profile"

const TABS: { key: Tab; label: string; icon: typeof Home }[] = [
  { key: "home", label: "Home", icon: Home },
  { key: "attendance", label: "Attendance", icon: Clock },
  { key: "leaves", label: "Leaves", icon: Calendar },
  { key: "payslips", label: "Salary", icon: Wallet },
  { key: "profile", label: "Profile", icon: User },
]

export default function App() {
  const [session, setSession] = useState<AuthSession | null>(null)
  const [activeTab, setActiveTab] = useState<Tab>("home")
  const [restoring, setRestoring] = useState(true)

  // Restore a persisted session so users stay signed in across app restarts.
  useEffect(() => {
    (async () => {
      try {
        const saved = await loadSession()
        if (saved?.session?.token) {
          setApiConfig(saved.baseUrl, saved.workspace)
          setAuthToken(saved.session.token)
          // Only keep the session if the server still accepts it and the user is
          // an employee: platform users and unlinked accounts cannot use ESS.
          const current = await api.getSession()
          const eligible = current.authenticated && current.surface === "tenant" && Boolean(current.user?.employeeId)
          if (!eligible) throw new Error("SESSION_INELIGIBLE")
          setSession(saved.session as AuthSession)
        }
      } catch {
        // Corrupt, expired, or ineligible session — start clean at login.
        await clearSession().catch(() => {})
        setAuthToken(null)
        setApiConfig(undefined, "")
      }
      finally { setRestoring(false) }
    })()
  }, [])

  const handleLoginSuccess = async (sess: AuthSession) => {
    if (!sess.tenant || !sess.user?.employeeId) {
      setAuthToken(null)
      Alert.alert(
        "Employee profile required",
        "This account is not linked to an employee record. Ask your HR administrator to link it before using the mobile app.",
      )
      return
    }
    setSession(sess)
    try {
      const stored: StoredSession = { session: sess, baseUrl: API_BASE_URL, workspace: getApiWorkspace() }
      try { await saveSession(stored) } catch { /* secure storage unavailable on this platform */ }
    } catch { /* persistence is best-effort */ }
  }

  const handleLogout = async () => {
    try { await api.logout() } catch { /* clear local session regardless */ }
    try { await clearSession() } catch { /* noop */ }
    setAuthToken(null)
    setApiConfig(undefined, "")
    setSession(null)
    setActiveTab("home")
  }

  useEffect(() => {
    setOnUnauthorized(() => {
      void clearSession().catch(() => {})
      setAuthToken(null)
      setApiConfig(undefined, "")
      setSession(null)
      setActiveTab("home")
    })
    return () => setOnUnauthorized(null)
  }, [])

  if (restoring) {
    return (
      <SafeAreaView style={styles.container}>
        <StatusBar barStyle="dark-content" backgroundColor="#ffffff" />
        <View style={{ flex: 1, alignItems: "center", justifyContent: "center" }}>
          <ActivityIndicator size="large" color="#047857" />
        </View>
      </SafeAreaView>
    )
  }

  if (!session) {
    return (
      <SafeAreaView style={styles.container}>
        <StatusBar barStyle="dark-content" backgroundColor="#f8fafc" />
        <LoginScreen onLoginSuccess={handleLoginSuccess} />
      </SafeAreaView>
    )
  }

  return (
    <SafeAreaView style={styles.container}>
      <StatusBar barStyle="dark-content" backgroundColor="#ffffff" />

      {/* Screen Body */}
      <View style={styles.content}>
        {activeTab === "home" && (
          <HomeScreen
            onLogout={handleLogout}
            onNavigate={(tab) => setActiveTab(tab as Tab)}
          />
        )}
        {activeTab === "attendance" && <AttendanceScreen />}
        {activeTab === "leaves" && <LeavesScreen />}
        {activeTab === "payslips" && <PayslipsScreen />}
        {activeTab === "profile" && <ProfileScreen onLogout={handleLogout} />}
      </View>

      {/* Bottom Navigation Bar */}
      <View style={styles.navBar}>
        {TABS.map(({ key, label, icon: Icon }) => {
          const active = activeTab === key
          return (
            <TouchableOpacity
              key={key}
              accessibilityRole="tab"
              accessibilityLabel={label}
              accessibilityState={{ selected: active }}
              style={[styles.navItem, active && styles.navItemActive]}
              onPress={() => setActiveTab(key)}
            >
              <Icon size={22} color={active ? "#047857" : "#78716c"} />
              <Text style={[styles.navLabel, active && styles.navLabelActive]}>{label}</Text>
            </TouchableOpacity>
          )
        })}
      </View>
    </SafeAreaView>
  )
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: "#ffffff",
    paddingTop: Platform.OS === "android" ? 30 : 0,
  },
  content: {
    flex: 1,
  },
  navBar: {
    flexDirection: "row",
    backgroundColor: "#ffffff",
    borderTopWidth: 1,
    borderTopColor: "#e2e8f0",
    paddingVertical: 8,
    paddingBottom: Platform.OS === "ios" ? 18 : 8,
    elevation: 8,
    shadowColor: "#000",
    shadowOffset: { width: 0, height: -2 },
    shadowOpacity: 0.05,
    shadowRadius: 4,
  },
  navItem: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
    paddingVertical: 4,
  },
  navItemActive: {
    transform: [{ scale: 1.05 }],
  },
  navLabel: {
    fontSize: 11,
    fontWeight: "600",
    color: "#78716c",
    marginTop: 3,
  },
  navLabelActive: {
    color: "#047857",
    fontWeight: "700",
  },
})
