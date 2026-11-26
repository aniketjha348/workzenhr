import React, { useState, useEffect } from "react"
import { StyleSheet, Text, View, ScrollView, ActivityIndicator, RefreshControl } from "react-native"
import { api } from "../lib/api"
import { CalendarCheck, Clock, AlertTriangle } from "lucide-react-native"

export function AttendanceScreen() {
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
      setError(err.message || "Could not load attendance")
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

  const today = data?.todayAttendance
  const month = data?.attendanceThisMonth

  return (
    <ScrollView style={styles.container} contentContainerStyle={styles.scroll} refreshControl={<RefreshControl refreshing={loading} onRefresh={loadData} colors={["#047857"]} />}>
      {error && <Text accessibilityRole="alert" style={styles.errorText}>{error} Pull down to retry.</Text>}
      <Text style={styles.pageTitle}>Attendance History</Text>

      {/* Today's Status Banner */}
      <View style={styles.todayCard}>
        <Text style={styles.sectionHeader}>Today's Punch Status</Text>
        <View style={styles.punchRow}>
          <View>
            <Text style={styles.punchLabel}>Check In</Text>
            <Text style={styles.punchVal}>{today?.checkInAt || "Not yet"}</Text>
          </View>
          <View>
            <Text style={styles.punchLabel}>Check Out</Text>
            <Text style={styles.punchVal}>{today?.checkOutAt || "Pending"}</Text>
          </View>
          <View>
            <Text style={styles.punchLabel}>Status</Text>
            <Text style={[styles.statusBadge, today?.status === "LATE" ? styles.late : styles.present]}>
              {today?.status || "PENDING"}
            </Text>
          </View>
        </View>
        {today?.note && <Text style={styles.noteText}>Note: {today.note}</Text>}
      </View>

      {/* Month Analytics */}
      <Text style={[styles.sectionHeader, { marginTop: 20 }]}>Monthly Aggregate</Text>
      <View style={styles.metricGrid}>
        <View style={styles.metricItem}>
          <Text style={styles.metricNum}>{month?.present || 0}</Text>
          <Text style={styles.metricLabel}>Present Days</Text>
        </View>
        <View style={styles.metricItem}>
          <Text style={[styles.metricNum, { color: "#d97706" }]}>{month?.late || 0}</Text>
          <Text style={styles.metricLabel}>Late Marks</Text>
        </View>
        <View style={styles.metricItem}>
          <Text style={[styles.metricNum, { color: "#dc2626" }]}>{month?.absent || 0}</Text>
          <Text style={styles.metricLabel}>Absences</Text>
        </View>
        <View style={styles.metricItem}>
          <Text style={[styles.metricNum, { color: "#0284c7" }]}>{month?.leave || 0}</Text>
          <Text style={styles.metricLabel}>Approved Leave</Text>
        </View>
      </View>

      {/* Shift Rules */}
      <View style={styles.shiftCard}>
        <Clock size={16} color="#047857" />
        <View style={{ marginLeft: 8 }}>
          <Text style={styles.shiftTitle}>General Corporate Shift (IST)</Text>
          <Text style={styles.shiftTiming}>09:00 AM - 06:00 PM · 15 Min Grace Period</Text>
        </View>
      </View>
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: "#f4f4f5" },
  scroll: { padding: 20 },
  center: { flex: 1, justifyContent: "center", alignItems: "center" },
  errorText: { color: "#b91c1c", fontSize: 12, marginBottom: 12 },
  pageTitle: { fontSize: 20, fontWeight: "700", color: "#18181b", marginBottom: 16 },
  sectionHeader: { fontSize: 13, fontWeight: "600", color: "#52525b", marginBottom: 8 },
  todayCard: {
    backgroundColor: "#fff",
    borderRadius: 14,
    padding: 16,
    borderWidth: 1,
    borderColor: "#e4e4e7",
  },
  punchRow: { flexDirection: "row", justifyContent: "space-between", marginTop: 8 },
  punchLabel: { fontSize: 11, color: "#71717a" },
  punchVal: { fontSize: 15, fontWeight: "700", color: "#18181b", marginTop: 2 },
  statusBadge: { fontSize: 11, fontWeight: "700", paddingHorizontal: 8, paddingVertical: 3, borderRadius: 6, overflow: "hidden", marginTop: 2 },
  present: { backgroundColor: "#ecfdf5", color: "#047857" },
  late: { backgroundColor: "#fef3c7", color: "#b45309" },
  noteText: { fontSize: 11, color: "#71717a", marginTop: 10, fontStyle: "italic" },
  metricGrid: { flexDirection: "row", gap: 8 },
  metricItem: {
    flex: 1,
    backgroundColor: "#fff",
    padding: 12,
    borderRadius: 10,
    alignItems: "center",
    borderWidth: 1,
    borderColor: "#e4e4e7",
  },
  metricNum: { fontSize: 18, fontWeight: "700", color: "#047857" },
  metricLabel: { fontSize: 10, color: "#71717a", marginTop: 2, textAlign: "center" },
  shiftCard: {
    flexDirection: "row",
    alignItems: "center",
    backgroundColor: "#ecfdf5",
    padding: 14,
    borderRadius: 10,
    marginTop: 20,
    borderWidth: 1,
    borderColor: "#a7f3d0",
  },
  shiftTitle: { fontSize: 12, fontWeight: "600", color: "#065f46" },
  shiftTiming: { fontSize: 11, color: "#047857", marginTop: 2 },
})
