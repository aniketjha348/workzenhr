import React from "react"
import { Text, TouchableOpacity, View } from "react-native"
import { CalendarCheck, CalendarX, Wallet } from "lucide-react-native"
import { styles } from "../home-screen.styles"

export function QuickActions({ onNavigate }: { onNavigate: (tab: string) => void }) {
  return (
      <View style={styles.quickActions}>
        <TouchableOpacity accessibilityRole="button" accessibilityLabel="Open attendance log" style={styles.actionTile} onPress={() => onNavigate("attendance")}>
          <CalendarCheck size={20} color="#047857" />
          <Text style={styles.actionTitle}>Attendance Log</Text>
          <Text style={styles.actionDesc}>View punch history & late minutes</Text>
        </TouchableOpacity>
        <TouchableOpacity accessibilityRole="button" accessibilityLabel="Apply leave" style={styles.actionTile} onPress={() => onNavigate("leaves")}>
          <CalendarX size={20} color="#0284c7" />
          <Text style={styles.actionTitle}>Apply Leave</Text>
          <Text style={styles.actionDesc}>Casual, sick & privilege balances</Text>
        </TouchableOpacity>
        <TouchableOpacity accessibilityRole="button" accessibilityLabel="View salary slip" style={styles.actionTile} onPress={() => onNavigate("payslips")}>
          <Wallet size={20} color="#7c3aed" />
          <Text style={styles.actionTitle}>Salary Slip</Text>
          <Text style={styles.actionDesc}>EPF, ESI & TDS tax breakdown</Text>
        </TouchableOpacity>
      </View>
  )
}
