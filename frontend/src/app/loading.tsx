import { Splash } from "@/components/layout/Splash";

// Route-level fallback while a segment streams. The app is a client SPA, so
// this mostly covers the first paint of a server-rendered segment.
export default function Loading() {
  return <Splash />;
}
