import React from "react"
import { Text, View } from "react-native"
import { CalendarCheck, CalendarX, Wallet } from "lucide-react-native"
import { styles } from "../home-screen.styles"

export function StatsGrid({ data }: { data: any }) {
  return (
      <View>
      <Text style={styles.sectionTitle}>This Month's Summary</Text>
      <View style={styles.statsGrid}>
        <View style={styles.statCard}>
          <CalendarCheck size={18} color="#059669" />
          <Text style={styles.statNum}>{data?.attendanceThisMonth?.present ?? 0}</Text>
          <Text style={styles.statLabel}>Present Days</Text>
        </View>
        <View style={styles.statCard}>
          <CalendarX size={18} color="#dc2626" />
          <Text style={styles.statNum}>{data?.attendanceThisMonth?.absent ?? 0}</Text>
          <Text style={styles.statLabel}>Absent Days</Text>
        </View>
        <View style={styles.statCard}>
          <Wallet size={18} color="#0284c7" />
          <Text style={styles.statNum}>{data?.balances?.reduce((acc: number, b: any) => acc + Math.max(0, (b.entitled || 0) - (b.used || 0)), 0) ?? 0}</Text>
          <Text style={styles.statLabel}>Leaves Left</Text>
        </View>
      </View>
      </View>
  )
}
