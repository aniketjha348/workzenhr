import React from "react"
import { Text, View } from "react-native"
import { styles } from "../login-screen.styles"

export function BrandHeader() {
  return (
        <View style={styles.header}>
          <View style={styles.logoBadge}>
            <Text style={styles.logoText}>W</Text>
          </View>
          <Text style={styles.brandTitle}>WorkZen HR</Text>
          <Text style={styles.brandSubtitle}>Mobile Employee Self-Service (ESS)</Text>
        </View>
  )
}
