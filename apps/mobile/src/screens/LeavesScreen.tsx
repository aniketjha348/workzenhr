import React, { useState, useEffect } from "react"
import {
  StyleSheet,
  Text,
  View,
  ScrollView,
  TouchableOpacity,
  TextInput,
  ActivityIndicator,
  Alert,
  RefreshControl,
} from "react-native"
import { api } from "../lib/api"
import { Calendar, Plus, CheckCircle, Clock } from "lucide-react-native"

export function LeavesScreen() {
  const [loading, setLoading] = useState(true)
  const [data, setData] = useState<any>(null)
  const [error, setError] = useState<string | null>(null)
  const [applying, setApplying] = useState(false)
  const [showForm, setShowForm] = useState(false)

  // Leave Form
  const [leaveTypeId, setLeaveTypeId] = useState("")
  const [startDate, setStartDate] = useState("")
  const [endDate, setEndDate] = useState("")
  const [reason, setReason] = useState("")

  const loadData = async () => {
    try {
      setLoading(true)
      setError(null)
      const res = await api.getEssDashboard()
      setData(res)
      if (res.balances?.length > 0 && !leaveTypeId) {
        // A balance row id is NOT a leave type id — sending it made the server look up
        // a LeaveType that does not exist. The ESS payload now includes leaveType.id.
        setLeaveTypeId(res.balances[0].leaveTypeId || res.balances[0].leaveType?.id || "")
      }
    } catch (err: any) {
      setError(err.message || "Could not load leave data")
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    loadData()
  }, [])

  const handleApply = async () => {
    if (!leaveTypeId || !startDate || !endDate || !reason.trim()) {
      Alert.alert("Error", "Select a leave type, dates and provide a reason")
      return
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(startDate) || !/^\d{4}-\d{2}-\d{2}$/.test(endDate)) {
      Alert.alert("Error", "Dates must be in YYYY-MM-DD format")
      return
    }
    if (endDate < startDate) {
      Alert.alert("Error", "End date must be on or after the start date")
      return
    }
    setApplying(true)
    try {
      await api.applyLeave({ leaveTypeId, startDate, endDate, reason })
      Alert.alert("Success", "Leave request submitted to reporting manager")
      setShowForm(false)
      setReason("")
      await loadData()
    } catch (err: any) {
      Alert.alert("Application Failed", err.message || "Failed to submit leave")
    } finally {
      setApplying(false)
    }
  }

  if (loading && !data) {
    return (
      <View style={styles.center}>
        <ActivityIndicator size="large" color="#047857" />
      </View>
    )
  }

  return (
    <ScrollView style={styles.container} contentContainerStyle={styles.scroll} refreshControl={<RefreshControl refreshing={loading} onRefresh={loadData} colors={["#047857"]} />}>
      {error && <Text accessibilityRole="alert" style={styles.errorText}>{error} Pull down to retry.</Text>}
      <View style={styles.headerRow}>
        <Text style={styles.pageTitle}>Leaves & Time Off</Text>
        <TouchableOpacity accessibilityRole="button" accessibilityLabel={showForm ? "Close leave form" : "Apply for leave"} style={styles.newBtn} onPress={() => setShowForm(!showForm)}>
          <Plus size={14} color="#fff" />
          <Text style={styles.newBtnText}>{showForm ? "Cancel" : "Apply"}</Text>
        </TouchableOpacity>
      </View>

      {/* Leave Balances Cards */}
      <Text style={styles.sectionHeader}>Annual Leave Balances</Text>
      <View style={styles.balanceGrid}>
        {data?.balances?.map((b: any) => (
          <View key={b.id} style={styles.balanceCard}>
            <Text style={styles.balCode}>{b.leaveType?.code || "LV"}</Text>
            <Text style={styles.balNum}>{Math.max(0, (b.entitled ?? 0) - (b.used ?? 0))}</Text>
            <Text style={styles.balName}>{b.leaveType?.name || "Leave"}</Text>
            <Text style={styles.balTotal}>of {b.entitled ?? 0} allocated</Text>
          </View>
        ))}
      </View>

      {/* Apply Form Dropdown */}
      {showForm && (
        <View style={styles.formCard}>
          <Text style={styles.formTitle}>New Leave Application</Text>
          <Text style={styles.label}>Start Date (YYYY-MM-DD)</Text>
          <TextInput style={styles.input} value={startDate} onChangeText={setStartDate} />

          <Text style={[styles.label, { marginTop: 10 }]}>End Date (YYYY-MM-DD)</Text>
          <TextInput style={styles.input} value={endDate} onChangeText={setEndDate} />

          <Text style={[styles.label, { marginTop: 10 }]}>Reason for Absence</Text>
          <TextInput
            style={[styles.input, { height: 64, textAlignVertical: "top" }]}
            value={reason}
            onChangeText={setReason}
            placeholder="Family function, medical appointment, etc."
            multiline
          />

          <TouchableOpacity style={styles.submitBtn} onPress={handleApply} disabled={applying}>
            {applying ? <ActivityIndicator color="#fff" /> : <Text style={styles.submitText}>Submit for Approval</Text>}
          </TouchableOpacity>
        </View>
      )}

      {/* Recent Leave Requests */}
      <Text style={[styles.sectionHeader, { marginTop: 24 }]}>Recent Leave Applications</Text>
      {data?.leaveRequests?.length > 0 ? (
        data.leaveRequests.map((r: any) => (
          <View key={r.id} style={styles.requestItem}>
            <View>
              <Text style={styles.reqType}>{r.leaveType?.name || "Leave"}</Text>
              <Text style={styles.reqDates}>{r.startDate} to {r.endDate}</Text>
              {r.reason && <Text style={styles.reqReason}>"{r.reason}"</Text>}
            </View>
            <View style={[styles.reqStatus, r.status === "APPROVED" ? styles.approved : styles.pending]}>
              <Text style={[styles.statusText, r.status === "APPROVED" ? styles.approvedText : styles.pendingText]}>
                {r.status}
              </Text>
            </View>
          </View>
        ))
      ) : (
        <Text style={styles.emptyText}>No leave requests recorded yet.</Text>
      )}
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: "#f4f4f5" },
  scroll: { padding: 20 },
  center: { flex: 1, justifyContent: "center", alignItems: "center" },
  errorText: { color: "#b91c1c", fontSize: 12, marginBottom: 12 },
  headerRow: { flexDirection: "row", justifyContent: "space-between", alignItems: "center", marginBottom: 16 },
  pageTitle: { fontSize: 20, fontWeight: "700", color: "#18181b" },
  newBtn: { flexDirection: "row", alignItems: "center", gap: 4, backgroundColor: "#047857", minHeight: 44, paddingVertical: 6, paddingHorizontal: 12, borderRadius: 8 },
  newBtnText: { color: "#fff", fontSize: 12, fontWeight: "600" },
  sectionHeader: { fontSize: 13, fontWeight: "600", color: "#52525b", marginBottom: 10 },
  balanceGrid: { flexDirection: "row", gap: 8 },
  balanceCard: { flex: 1, backgroundColor: "#fff", padding: 12, borderRadius: 12, alignItems: "center", borderWidth: 1, borderColor: "#e4e4e7" },
  balCode: { fontSize: 10, fontWeight: "700", color: "#047857", backgroundColor: "#ecfdf5", paddingHorizontal: 6, paddingVertical: 2, borderRadius: 4 },
  balNum: { fontSize: 22, fontWeight: "800", color: "#18181b", marginVertical: 4 },
  balName: { fontSize: 11, fontWeight: "600", color: "#3f3f46" },
  balTotal: { fontSize: 12, color: "#78716c", marginTop: 2 },
  formCard: { backgroundColor: "#fff", borderRadius: 14, padding: 16, marginTop: 14, borderWidth: 1, borderColor: "#047857" },
  formTitle: { fontSize: 14, fontWeight: "700", color: "#047857", marginBottom: 12 },
  label: { fontSize: 11, fontWeight: "600", color: "#52525b", marginBottom: 4 },
  input: { borderWidth: 1, borderColor: "#e4e4e7", borderRadius: 8, paddingHorizontal: 10, paddingVertical: 8, fontSize: 13, backgroundColor: "#fafafa" },
  submitBtn: { backgroundColor: "#047857", paddingVertical: 12, borderRadius: 8, alignItems: "center", marginTop: 14 },
  submitText: { color: "#fff", fontSize: 13, fontWeight: "700" },
  requestItem: { backgroundColor: "#fff", padding: 14, borderRadius: 10, marginBottom: 8, flexDirection: "row", justifyContent: "space-between", alignItems: "center", borderWidth: 1, borderColor: "#e4e4e7" },
  reqType: { fontSize: 13, fontWeight: "600", color: "#18181b" },
  reqDates: { fontSize: 11, color: "#71717a", marginTop: 2 },
  reqReason: { fontSize: 12, color: "#78716c", marginTop: 4, fontStyle: "italic" },
  reqStatus: { paddingHorizontal: 8, paddingVertical: 4, borderRadius: 6 },
  approved: { backgroundColor: "#ecfdf5" },
  pending: { backgroundColor: "#fef3c7" },
  statusText: { fontSize: 10, fontWeight: "700" },
  approvedText: { color: "#047857" },
  pendingText: { color: "#b45309" },
  emptyText: { fontSize: 12, color: "#78716c", fontStyle: "italic" },
})
