import React, { useState, useEffect } from "react"
import { ActivityIndicator, Alert, ScrollView, Text, View } from "react-native"
import * as Location from "expo-location"
import { api } from "../lib/api"
import { styles } from "./home-screen.styles"
import { HOME_ERRORS } from "./home/home-data"
import { ProfileHeader } from "./home/profile-header"
import { PunchCard } from "./home/punch-card"
import { StatsGrid } from "./home/stats-grid"
import { QuickActions } from "./home/quick-actions"
import { Announcements } from "./home/announcements"

export function HomeScreen({ onLogout, onNavigate }: { onLogout: () => void; onNavigate: (tab: string) => void }) {
  const [loading, setLoading] = useState(true)
  const [data, setData] = useState<any>(null)
  const [punching, setPunching] = useState(false)
  const [currentTime, setCurrentTime] = useState("")
  const [error, setError] = useState<string | null>(null)

  const loadData = async () => {
    try {
      setLoading(true)
      setError(null)
      const res = await api.getEssDashboard()
      setData(res)
    } catch (err: any) {
      setError(err.message || HOME_ERRORS.load)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    loadData()
    const timer = setInterval(() => {
      const now = new Date()
      setCurrentTime(now.toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit", second: "2-digit" }))
    }, 1000)
    return () => clearInterval(timer)
  }, [])

  const handlePunch = async (action: "check-in" | "check-out") => {
    setPunching(true)
    try {
      const { status } = await Location.requestForegroundPermissionsAsync()
      if (status !== "granted") {
        Alert.alert("Location Permission Required", "Please enable location access to punch attendance from mobile.")
        return
      }
      const pos = await Location.getCurrentPositionAsync({ accuracy: Location.Accuracy.High })
      const res = await api.punchAttendance({
        action,
        method: "MOBILE_GPS",
        latitude: pos.coords.latitude,
        longitude: pos.coords.longitude,
        accuracy: pos.coords.accuracy ?? undefined,
      })
      Alert.alert("Attendance Recorded", res.message)
      await loadData()
    } catch (err: any) {
      Alert.alert("Punch Failed", err.message || HOME_ERRORS.punch)
    } finally {
      setPunching(false)
    }
  }

  if (loading && !data) {
    return (
      <View style={styles.center}>
        <ActivityIndicator size="large" color="#047857" />
        <Text style={styles.loadingText}>Syncing with WorkZen HR…</Text>
      </View>
    )
  }

  const employee = data?.employee
  const todayRec = data?.todayAttendance
  const isCheckedIn = !!todayRec?.checkInAt
  const isCheckedOut = !!todayRec?.checkOutAt

  return (
    <ScrollView style={styles.container} contentContainerStyle={styles.scroll}>
      {error && <Text accessibilityRole="alert" style={styles.errorText}>{error}</Text>}
      <ProfileHeader employee={employee} onLogout={onLogout} />

      <PunchCard
        currentTime={currentTime}
        todayRec={todayRec}
        isCheckedIn={isCheckedIn}
        isCheckedOut={isCheckedOut}
        punching={punching}
        onPunch={handlePunch}
      />

      <StatsGrid data={data} />

      <QuickActions onNavigate={onNavigate} />

      <Announcements items={data?.announcements} />
    </ScrollView>
  )
}
