import React from "react"
import { ActivityIndicator, Text, TextInput, TouchableOpacity, View } from "react-native"
import { Mail, Phone, ShieldCheck, Smartphone } from "lucide-react-native"
import { styles } from "../login-screen.styles"

// The identifier alone decides the delivery channel — email → email OTP,
// phone → SMS OTP. There is no manual channel selection.
export function OtpForm({ identifier, onIdentifier, otpSent, otpCode, onOtpCode, simulatedOtp, loading, onSendOtp, onVerifyOtp }: {
  identifier: string
  onIdentifier: (value: string) => void
  otpSent: boolean
  otpCode: string
  onOtpCode: (value: string) => void
  simulatedOtp: string | null
  loading: boolean
  onSendOtp: () => void
  onVerifyOtp: () => void
}) {
  const looksLikePhone = !identifier.includes("@") && identifier.replace(/\D/g, "").length >= 6
  return (
    <View>
      <Text style={styles.label}>Work Email or 10-Digit Mobile</Text>
      <View style={styles.inputRow}>
        {looksLikePhone ? <Phone size={18} color="#047857" style={styles.icon} /> : <Mail size={18} color="#71717a" style={styles.icon} />}
        <TextInput
          style={styles.input}
          value={identifier}
          onChangeText={onIdentifier}
          placeholder="name@company.com or 9991488166"
          keyboardType="email-address"
          autoCapitalize="none"
          accessibilityLabel="Work email or mobile number"
        />
      </View>
      <View style={{ flexDirection: "row", alignItems: "center", gap: 4, marginTop: 6 }}>
        {looksLikePhone ? <Smartphone size={12} color="#047857" /> : <Mail size={12} color="#71717a" />}
        <Text style={{ fontSize: 11, color: looksLikePhone ? "#047857" : "#71717a" }}>
          {looksLikePhone ? "We'll text the code to this mobile number" : "We'll email the code to this address"}
        </Text>
      </View>

      {otpSent && (
        <View style={{ marginTop: 12 }}>
          <Text style={styles.label}>Enter 6-Digit OTP</Text>
          <View style={styles.inputRow}>
            <ShieldCheck size={18} color="#047857" style={styles.icon} />
            <TextInput
              style={[styles.input, { letterSpacing: 6, fontWeight: "bold" }]}
              value={otpCode}
              onChangeText={onOtpCode}
              placeholder="••••••"
              keyboardType="number-pad"
              maxLength={6}
              accessibilityLabel="6 digit OTP code"
            />
          </View>
          {__DEV__ && simulatedOtp && (
            <Text style={styles.devHint}>Dev OTP Preview: {simulatedOtp}</Text>
          )}
        </View>
      )}

      <TouchableOpacity
        style={styles.primaryBtn}
        onPress={otpSent ? onVerifyOtp : onSendOtp}
        disabled={loading}
        accessibilityRole="button"
        accessibilityLabel={otpSent ? "Verify and sign in" : "Send 6 digit OTP"}
      >
        {loading ? (
          <ActivityIndicator color="#fff" />
        ) : (
          <Text style={styles.primaryBtnText}>{otpSent ? "Verify & Sign In" : "Send 6-Digit OTP"}</Text>
        )}
      </TouchableOpacity>
    </View>
  )
}
