import React from "react"
import { Text, TextInput, View } from "react-native"
import { Building } from "lucide-react-native"
import { styles } from "../login-screen.styles"

export function WorkspaceInput({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  return (
          <View>
          <Text style={styles.label}>Organization Workspace</Text>
          <View style={styles.inputRow}>
            <Building size={18} color="#047857" style={styles.icon} />
            <TextInput
              style={styles.input}
              value={value}
              onChangeText={onChange}
              placeholder="e.g. acme"
              autoCapitalize="none"
            />
            <Text style={styles.suffix}>.workzenhr.in</Text>
          </View>
          </View>
  )
}
