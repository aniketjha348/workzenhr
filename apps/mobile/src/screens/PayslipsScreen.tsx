import React, { useState, useEffect } from "react"
import { StyleSheet, Text, View, ScrollView, TouchableOpacity, ActivityIndicator, Alert, RefreshControl } from "react-native"
import { api } from "../lib/api"
import { Download, ShieldCheck } from "lucide-react-native"

type SlipLine = { name?: string; amount?: number }

// `earnings` / `deductions` / `taxBreakup` are JSON strings on the Payslip model.
function parseLines(value: unknown): SlipLine[] {
  try {
    const parsed = typeof value === "string" ? JSON.parse(value) : value
    if (!Array.isArray(parsed)) return []
    return parsed.filter((line): line is SlipLine => !!line && typeof line === "object")
  } catch {
    return []
  }
}

const money = (v: unknown) => (typeof v === "number" ? `₹${v.toLocaleString("en-IN")}` : "—")

export function PayslipsScreen() {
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
      setError(err.message || "Could not load payslips")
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

  const payslips = data?.payslips || []

  return (
    <ScrollView style={styles.container} contentContainerStyle={styles.scroll} refreshControl={<RefreshControl refreshing={loading} onRefresh={loadData} colors={["#047857"]} />}>
      {error && <Text accessibilityRole="alert" style={styles.errorText}>{error} Pull down to retry.</Text>}
      <Text style={styles.pageTitle}>Monthly Salary Slips</Text>
      <Text style={styles.pageSubtitle}>Indian Statutory Payroll (EPF · ESI · PT · TDS)</Text>

      {payslips.length > 0 ? (
        payslips.map((p: any) => {
          const deductionLines = parseLines(p.deductions)
          const earningLines = parseLines(p.earnings)

          return (
            <View key={p.id} style={styles.slipCard}>
              <View style={styles.slipHeader}>
                <View>
                  <Text style={styles.periodText}>{p.payrollRun?.period || "—"}</Text>
                  <Text style={styles.disbursedText}>
                    {p.payrollRun?.status === "PAID" ? "Paid via bank transfer" : p.payrollRun?.status || "Payslip"}
                  </Text>
                </View>
                <View style={styles.verifiedBadge}>
                  <ShieldCheck size={12} color="#047857" />
                  <Text style={styles.verifiedText}>Statutory</Text>
                </View>
              </View>

              <View style={styles.netRow}>
                <Text style={styles.netLabel}>Net Take-Home Pay</Text>
                <Text style={styles.netAmount}>{money(p.netPay)}</Text>
              </View>

              {/* Earnings and deductions breakdown */}
              <View style={styles.breakdownBox}>
                <View style={styles.breakdownRow}>
                  <Text style={styles.breakdownLabel}>Gross Earnings:</Text>
                  <Text style={styles.breakdownVal}>{money(p.gross)}</Text>
                </View>
                {earningLines.length > 0 && earningLines.map((line, i) => (
                  <View key={`earn-${line.name || i}`} style={styles.breakdownRow}>
                    <Text style={styles.breakdownLabel}>{line.name || "Earning"}</Text>
                    <Text style={styles.breakdownVal}>{money(line.amount)}</Text>
                  </View>
                ))}
                {deductionLines.length > 0 ? deductionLines.map((line, i) => (
                  <View key={`ded-${line.name || i}`} style={styles.breakdownRow}>
                    <Text style={styles.breakdownLabel}>{line.name || "Deduction"}</Text>
                    <Text style={styles.breakdownDeduct}>{typeof line.amount === "number" ? `-₹${line.amount.toLocaleString("en-IN")}` : "—"}</Text>
                  </View>
                )) : (
                  <View style={styles.breakdownRow}>
                    <Text style={styles.breakdownLabel}>Deductions</Text>
                    <Text style={styles.breakdownVal}>None this month</Text>
                  </View>
                )}
                <View style={styles.breakdownRow}>
                  <Text style={styles.breakdownLabel}>Total Deductions:</Text>
                  <Text style={styles.breakdownDeduct}>{money(p.totalDeductions)}</Text>
                </View>
              </View>

              <TouchableOpacity
                accessibilityRole="button"
                accessibilityLabel="Open full payslip on the web"
                style={styles.downloadBtn}
                onPress={() => Alert.alert("View Payslip", "Open your payslip in the web workspace to print or save a PDF.")}
              >
                <Download size={14} color="#047857" />
                <Text style={styles.downloadText}>View full payslip on web</Text>
              </TouchableOpacity>
            </View>
          )
        })
      ) : (
        <View style={styles.emptyCard}>
          <Text style={styles.emptyText}>No processed payslips for the current financial year.</Text>
        </View>
      )}
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: "#f4f4f5" },
  scroll: { padding: 20 },
  center: { flex: 1, justifyContent: "center", alignItems: "center" },
  pageTitle: { fontSize: 20, fontWeight: "700", color: "#18181b" },
  pageSubtitle: { fontSize: 11, color: "#71717a", marginTop: 2, marginBottom: 16 },
  slipCard: {
    backgroundColor: "#fff",
    borderRadius: 14,
    padding: 16,
    marginBottom: 14,
    borderWidth: 1,
    borderColor: "#e4e4e7",
  },
  slipHeader: { flexDirection: "row", justifyContent: "space-between", alignItems: "flex-start" },
  periodText: { fontSize: 15, fontWeight: "700", color: "#18181b" },
  disbursedText: { fontSize: 10, color: "#71717a", marginTop: 2 },
  verifiedBadge: { flexDirection: "row", alignItems: "center", gap: 3, backgroundColor: "#ecfdf5", paddingHorizontal: 6, paddingVertical: 2, borderRadius: 4 },
  verifiedText: { fontSize: 9, fontWeight: "600", color: "#065f46" },
  netRow: { marginVertical: 14, paddingVertical: 10, borderTopWidth: 1, borderBottomWidth: 1, borderColor: "#f4f4f5" },
  netLabel: { fontSize: 11, color: "#71717a" },
  netAmount: { fontSize: 28, fontWeight: "800", color: "#047857", marginTop: 2 },
  breakdownBox: { backgroundColor: "#fafafa", borderRadius: 8, padding: 10, gap: 6 },
  breakdownRow: { flexDirection: "row", justifyContent: "space-between" },
  breakdownLabel: { fontSize: 11, color: "#52525b" },
  breakdownVal: { fontSize: 11, fontWeight: "600", color: "#18181b" },
  breakdownDeduct: { fontSize: 11, fontWeight: "600", color: "#dc2626" },
  downloadBtn: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 6,
    marginTop: 14,
    paddingVertical: 10,
    borderRadius: 8,
    borderWidth: 1,
    borderColor: "#a7f3d0",
    backgroundColor: "#ecfdf5",
  },
  downloadText: { fontSize: 12, fontWeight: "600", color: "#065f46" },
  emptyCard: { backgroundColor: "#fff", padding: 24, borderRadius: 12, alignItems: "center", marginTop: 20 },
  emptyText: { fontSize: 12, color: "#78716c", fontStyle: "italic" },
  errorText: { color: "#b91c1c", fontSize: 12, marginBottom: 12 },
})
