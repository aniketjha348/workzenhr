import React from "react"
import { Text, View } from "react-native"
import { Megaphone } from "lucide-react-native"
import { styles } from "../home-screen.styles"

export function Announcements({ items }: { items: any[] | undefined }) {
  if (!items?.length) return null
  return (
        <View style={{ marginTop: 20 }}>
          <View style={{ flexDirection: "row", alignItems: "center", gap: 6, marginBottom: 8 }}>
            <Megaphone size={16} color="#d97706" />
            <Text style={styles.sectionTitle}>Company Updates</Text>
          </View>
          {items.map((a: any) => (
            <View key={a.id} style={styles.announceCard}>
              <Text style={styles.announceTitle}>{a.title}</Text>
              <Text style={styles.announceContent}>{a.content}</Text>
            </View>
          ))}
        </View>
  )
}
