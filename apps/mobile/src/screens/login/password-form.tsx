import React from "react"
import { ActivityIndicator, Text, TextInput, TouchableOpacity, View } from "react-native"
import { Lock, Mail } from "lucide-react-native"
import { styles } from "../login-screen.styles"

export function PasswordForm({ email, onEmail, password, onPassword, loading, onLogin }: {
  email: string
  onEmail: (value: string) => void
  password: string
  onPassword: (value: string) => void
  loading: boolean
  onLogin: () => void
}) {
  return (
            <View>
              <Text style={styles.label}>Email Address</Text>
              <View style={styles.inputRow}>
                <Mail size={18} color="#71717a" style={styles.icon} />
                <TextInput
                  style={styles.input}
                  value={email}
                  onChangeText={onEmail}
                  placeholder="owner@acme.com"
                  autoCapitalize="none"
                  keyboardType="email-address"
                />
              </View>

              <Text style={[styles.label, { marginTop: 12 }]}>Password</Text>
              <View style={styles.inputRow}>
                <Lock size={18} color="#71717a" style={styles.icon} />
                <TextInput
                  style={styles.input}
                  value={password}
                  onChangeText={onPassword}
                  placeholder="••••••••"
                  secureTextEntry
                />
              </View>

              <TouchableOpacity style={styles.primaryBtn} onPress={onLogin} disabled={loading}>
                {loading ? <ActivityIndicator color="#fff" /> : <Text style={styles.primaryBtnText}>Sign In with Password</Text>}
              </TouchableOpacity>
            </View>
  )
}
