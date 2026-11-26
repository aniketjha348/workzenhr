import { NextResponse } from "next/server";

// Public liveness endpoint for load balancers. Deliberately reveals nothing
// about the application.
export async function GET() {
  return NextResponse.json({ status: "ok" }, { headers: { "Cache-Control": "no-store" } });
}
