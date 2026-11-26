import React, { useState, useEffect } from "react"
import { StyleSheet, Text, View, ScrollView, TouchableOpacity, ActivityIndicator, Alert, RefreshControl } from "react-native"
import { api } from "../lib/api"
import { User, Building, Landmark, ShieldCheck, LogOut, Phone, Mail } from "lucide-react-native"

export function ProfileScreen({ onLogout }: { onLogout: () => void }) {
  const [loading, setLoading] = useState(true)
  const [data, setData] = useState<any>(null)
  const [error, setError] = useState<string | null>(null)

  const loadData = async () => {
    setLoading(true)
    setError(null)
    try {
      const res = await api.getEssDashboard()
      setData(res)
    } catch (err: any) {
      setError(err.message || "Could not load profile")
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { loadData() }, [])

  if (loading && !data) {
    return (
      <View style={styles.center}>
        <ActivityIndicator size="large" color="#047857" />
      </View>
    )
  }

  const emp = data?.employee

  return (
    <ScrollView style={styles.container} contentContainerStyle={styles.scroll} refreshControl={<RefreshControl refreshing={loading} onRefresh={loadData} colors={["#047857"]} />}>
      {error && <Text accessibilityRole="alert" style={styles.errorText}>{error} Pull down to retry.</Text>}
      {/* Avatar Card */}
      <View style={styles.profileHeader}>
        <View style={styles.avatar}>
          <Text style={styles.avatarText}>{(emp?.firstName || "U")[0].toUpperCase()}</Text>
        </View>
        <Text style={styles.name}>{emp?.firstName} {emp?.lastName}</Text>
        <Text style={styles.title}>{emp?.designation?.title || "Employee"}</Text>
        <Text style={styles.dept}>{emp?.department?.name || "—"} · ID: {emp?.employeeCode || emp?.code || "—"}</Text>
      </View>

      {/* Employment Details */}
      <Text style={styles.sectionHeader}>Employment Information</Text>
      <View style={styles.infoCard}>
        <View style={styles.infoRow}>
          <Text style={styles.infoLabel}>Work Email</Text>
          <Text style={styles.infoVal}>{emp?.email || "—"}</Text>
        </View>
        <View style={styles.infoRow}>
          <Text style={styles.infoLabel}>Mobile Number</Text>
          <Text style={styles.infoVal}>{emp?.phone || "—"}</Text>
        </View>
        <View style={styles.infoRow}>
          <Text style={styles.infoLabel}>Reporting Manager</Text>
          <Text style={styles.infoVal}>
            {emp?.manager ? `${emp.manager.firstName} ${emp.manager.lastName}` : "—"}
          </Text>
        </View>
        <View style={styles.infoRow}>
          <Text style={styles.infoLabel}>Date of Joining</Text>
          <Text style={styles.infoVal}>{emp?.joiningDate || emp?.hireDate || "—"}</Text>
        </View>
      </View>

      {/* Sign Out Button */}
      <TouchableOpacity style={styles.logoutBtn} onPress={onLogout}>
        <LogOut size={16} color="#dc2626" />
        <Text style={styles.logoutText}>Sign Out of WorkZen</Text>
      </TouchableOpacity>

      <Text style={styles.versionText}>WorkZen HR Mobile v1.0.0 · Enterprise Edition</Text>
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: "#f4f4f5" },
  scroll: { padding: 20 },
  center: { flex: 1, justifyContent: "center", alignItems: "center" },
  errorText: { color: "#b91c1c", fontSize: 12, marginBottom: 12 },
  profileHeader: { alignItems: "center", marginBottom: 20 },
  avatar: {
    width: 64,
    height: 64,
    borderRadius: 32,
    backgroundColor: "#047857",
    justifyContent: "center",
    alignItems: "center",
    marginBottom: 8,
  },
  avatarText: { fontSize: 28, fontWeight: "700", color: "#fff" },
  name: { fontSize: 20, fontWeight: "700", color: "#18181b" },
  title: { fontSize: 13, color: "#047857", fontWeight: "600", marginTop: 2 },
  dept: { fontSize: 11, color: "#71717a", marginTop: 2 },
  sectionHeader: { fontSize: 13, fontWeight: "600", color: "#52525b", marginTop: 14, marginBottom: 8 },
  infoCard: {
    backgroundColor: "#fff",
    borderRadius: 12,
    paddingHorizontal: 16,
    paddingVertical: 10,
    borderWidth: 1,
    borderColor: "#e4e4e7",
  },
  infoRow: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    paddingVertical: 9,
    borderBottomWidth: 1,
    borderBottomColor: "#f4f4f5",
  },
  infoLabel: { fontSize: 12, color: "#71717a" },
  infoVal: { fontSize: 12, fontWeight: "600", color: "#18181b" },
  mono: { fontFamily: "monospace", letterSpacing: 0.5 },
  logoutBtn: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 8,
    backgroundColor: "#fee2e2",
    paddingVertical: 12,
    borderRadius: 10,
    marginTop: 24,
  },
  logoutText: { color: "#dc2626", fontSize: 13, fontWeight: "700" },
  versionText: { textAlign: "center", fontSize: 10, color: "#a1a1aa", marginTop: 14 },
})
