import React from "react"
import { Text, TouchableOpacity, View } from "react-native"
import { Sparkles } from "lucide-react-native"
import { styles } from "../login-screen.styles"

export function DemoCredentials({ onUseDemo }: { onUseDemo: (workspace: string, identifier: string) => void }) {
  return __DEV__ ? (
          <View style={styles.demoBox}>
            <View style={{ flexDirection: "row", alignItems: "center", gap: 4 }}>
              <Sparkles size={14} color="#047857" />
              <Text style={styles.demoTitle}>1-Click Demo Login:</Text>
            </View>
            <TouchableOpacity
              accessibilityRole="button"
              accessibilityLabel="Use Acme demo owner credentials"
              style={styles.demoChip}
              onPress={() => onUseDemo("acme", "9991488166")}
            >
              <Text style={styles.demoChipText}>Acme Owner (Phone: 9991488166)</Text>
            </TouchableOpacity>
            <TouchableOpacity
              accessibilityRole="button"
              accessibilityLabel="Use Technova demo owner credentials"
              style={styles.demoChip}
              onPress={() => onUseDemo("technova", "owner@technova.com")}
            >
              <Text style={styles.demoChipText}>Technova Owner (Email: owner@technova.com)</Text>
            </TouchableOpacity>
          </View>
  ) : null
}
