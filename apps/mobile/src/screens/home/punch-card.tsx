import React from "react"
import { ActivityIndicator, Text, TouchableOpacity, View } from "react-native"
import { CheckCircle2, Clock, MapPin } from "lucide-react-native"
import { styles } from "../home-screen.styles"

export function PunchCard({ currentTime, todayRec, isCheckedIn, isCheckedOut, punching, onPunch }: {
  currentTime: string
  todayRec: any
  isCheckedIn: boolean
  isCheckedOut: boolean
  punching: boolean
  onPunch: (action: "check-in" | "check-out") => void
}) {
  return (
      <View style={styles.punchCard}>
        <View style={styles.punchHeader}>
          <Clock size={16} color="#047857" />
          <Text style={styles.istLabel}>Indian Standard Time (IST)</Text>
        </View>
        <Text style={styles.timeText}>{currentTime || "--:--:--"}</Text>
        <Text style={styles.dateText}>{new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "short", year: "numeric" })}</Text>

        {/* GPS Location Tag */}
        <View style={styles.locBadge}>
          <MapPin size={12} color="#059669" />
          <Text accessibilityLabel="Location captured by device" style={styles.locText}>Location captured by device</Text>
        </View>

        {/* Action Punch Button */}
        {isCheckedOut ? (
          <View style={styles.completedBadge}>
            <CheckCircle2 size={18} color="#047857" />
            <Text style={styles.completedText}>Day completed ({todayRec.checkInAt} - {todayRec.checkOutAt})</Text>
          </View>
        ) : isCheckedIn ? (
          <TouchableOpacity
            accessibilityRole="button"
            accessibilityLabel="Check out"
            style={[styles.punchBtn, styles.checkOutBtn]}
            onPress={() => onPunch("check-out")}
            disabled={punching}
          >
            {punching ? <ActivityIndicator color="#fff" /> : <Text style={styles.punchBtnText}>Check Out (In at {todayRec.checkInAt})</Text>}
          </TouchableOpacity>
        ) : (
          <TouchableOpacity
            accessibilityRole="button"
            accessibilityLabel="Check in with mobile GPS"
            style={[styles.punchBtn, styles.checkInBtn]}
            onPress={() => onPunch("check-in")}
            disabled={punching}
          >
            {punching ? <ActivityIndicator color="#fff" /> : <Text style={styles.punchBtnText}>Check In with Mobile GPS</Text>}
          </TouchableOpacity>
        )}
      </View>
  )
}
