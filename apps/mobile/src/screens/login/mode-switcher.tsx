import React from "react"
import { Text, TouchableOpacity, View } from "react-native"
import { styles } from "../login-screen.styles"

export type LoginTab = "otp" | "password"

export function ModeSwitcher({ tab, onTab }: { tab: LoginTab; onTab: (tab: LoginTab) => void }) {
  return (
          <View style={styles.tabContainer}>
            <TouchableOpacity
              style={[styles.tabButton, tab === "otp" && styles.tabActive]}
              onPress={() => onTab("otp")}
            >
              <Text style={[styles.tabText, tab === "otp" && styles.tabTextActive]}>OTP Login</Text>
            </TouchableOpacity>
            <TouchableOpacity
              style={[styles.tabButton, tab === "password" && styles.tabActive]}
              onPress={() => onTab("password")}
            >
              <Text style={[styles.tabText, tab === "password" && styles.tabTextActive]}>Password</Text>
            </TouchableOpacity>
          </View>
  )
}
