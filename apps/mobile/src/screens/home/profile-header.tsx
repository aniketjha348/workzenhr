import React from "react"
import { Text, TouchableOpacity, View } from "react-native"
import { LogOut } from "lucide-react-native"
import { styles } from "../home-screen.styles"

export function ProfileHeader({ employee, onLogout }: { employee: any; onLogout: () => void }) {
  return (
      <View style={styles.header}>
        <View>
          <Text style={styles.welcome}>Good day,</Text>
          <Text style={styles.name}>{employee?.firstName} {employee?.lastName}</Text>
          <Text style={styles.role}>{employee?.designation?.title || "Staff"} · {employee?.department?.name || "Operations"}</Text>
        </View>
        <TouchableOpacity accessibilityRole="button" accessibilityLabel="Sign out" style={styles.logoutBtn} onPress={onLogout}>
          <LogOut size={18} color="#ef4444" />
        </TouchableOpacity>
      </View>
  )
}
