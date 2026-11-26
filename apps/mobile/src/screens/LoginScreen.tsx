import React, { useState } from "react"
import { ActivityIndicator, Alert, KeyboardAvoidingView, Platform, ScrollView, Text, TouchableOpacity, View } from "react-native"
import { api, AuthSession, setApiConfig } from "../lib/api"
import { styles } from "./login-screen.styles"
import { FIELD_ERRORS } from "./login-screen.data"
import { BrandHeader } from "./login/brand-header"
import { WorkspaceInput } from "./login/workspace-input"
import { ModeSwitcher, type LoginTab } from "./login/mode-switcher"
import { OtpForm } from "./login/otp-form"
import { PasswordForm } from "./login/password-form"
import { DemoCredentials } from "./login/demo-credentials"

export function LoginScreen({ onLoginSuccess }: { onLoginSuccess: (session: any) => void }) {
  const [workspace, setWorkspace] = useState("")
  const [tab, setTab] = useState<LoginTab>("otp")
  const [fieldError, setFieldError] = useState<string | null>(null)

  // OTP inputs
  const [identifier, setIdentifier] = useState("")
  const [otpSent, setOtpSent] = useState(false)
  const [otpCode, setOtpCode] = useState("")
  const [simulatedOtp, setSimulatedOtp] = useState<string | null>(null)

  // Password inputs
  const [email, setEmail] = useState("")
  const [password, setPassword] = useState("")

  const [loading, setLoading] = useState(false)

  const handleSendOtp = async () => {
    if (!workspace.trim()) {
      setFieldError(FIELD_ERRORS.workspace)
      return
    }
    if (!identifier.trim()) {
      setFieldError(FIELD_ERRORS.identifier)
      return
    }
    setFieldError(null)
    setLoading(true)
    try {
      setApiConfig(undefined, workspace)
      const res = await api.sendOtp(identifier, workspace)
      setOtpSent(true)
      if (__DEV__ && res.simulatedOtp) {
        setSimulatedOtp(res.simulatedOtp)
      }
      Alert.alert("OTP Sent", res.message)
    } catch (err: any) {
      Alert.alert("OTP Error", err.message || "Failed to send OTP")
    } finally {
      setLoading(false)
    }
  }

  const handleVerifyOtp = async () => {
    if (otpCode.length !== 6) {
      setFieldError(FIELD_ERRORS.otpLength)
      return
    }
    setFieldError(null)
    setLoading(true)
    try {
      setApiConfig(undefined, workspace)
      const res = await api.verifyOtp(identifier, otpCode, workspace)
      Alert.alert("Success", `Welcome back, ${res.user.name}!`)
      onLoginSuccess(res)
    } catch (err: any) {
      Alert.alert("Verification Failed", err.message || "Invalid OTP code")
    } finally {
      setLoading(false)
    }
  }

  const handlePasswordLogin = async () => {
    if (!workspace.trim()) {
      setFieldError(FIELD_ERRORS.workspace)
      return
    }
    if (!email || !password) {
      setFieldError(FIELD_ERRORS.credentials)
      return
    }
    setFieldError(null)
    setLoading(true)
    try {
      setApiConfig(undefined, workspace)
      const res = await api.loginPassword(email, password, workspace)
      Alert.alert("Success", `Welcome back, ${res.user.name}!`)
      onLoginSuccess(res)
    } catch (err: any) {
      Alert.alert("Login Failed", err.message || "Invalid credentials")
    } finally {
      setLoading(false)
    }
  }

  return (
    <KeyboardAvoidingView behavior={Platform.OS === "ios" ? "padding" : "height"} style={styles.container}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <BrandHeader />

        <View style={styles.card}>
          {fieldError && <Text accessibilityRole="alert" style={styles.fieldError}>{fieldError}</Text>}

          <WorkspaceInput value={workspace} onChange={setWorkspace} />

          <ModeSwitcher tab={tab} onTab={setTab} />

          {tab === "otp" ? (
            <OtpForm
              identifier={identifier}
              onIdentifier={setIdentifier}
              otpSent={otpSent}
              otpCode={otpCode}
              onOtpCode={setOtpCode}
              simulatedOtp={simulatedOtp}
              loading={loading}
              onSendOtp={handleSendOtp}
              onVerifyOtp={handleVerifyOtp}
            />
          ) : (
            <PasswordForm
              email={email}
              onEmail={setEmail}
              password={password}
              onPassword={setPassword}
              loading={loading}
              onLogin={handlePasswordLogin}
            />
          )}

          <DemoCredentials
            onUseDemo={(nextWorkspace, nextIdentifier) => {
              setWorkspace(nextWorkspace)
              setTab("otp")
              setIdentifier(nextIdentifier)
              setOtpSent(false)
            }}
          />
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  )
}
