import { ImageResponse } from "next/og";

export const alt = "WorkZen HR — HR, payroll and people ops in one platform";
export const size = {
  width: 1200,
  height: 630,
};
export const contentType = "image/png";

export default function Image() {
  return new ImageResponse(
    (
      <div
        style={{
          width: "100%",
          height: "100%",
          display: "flex",
          flexDirection: "column",
          alignItems: "flex-start",
          justifyContent: "center",
          backgroundColor: "#0f172a",
          padding: "72px 80px",
        }}
      >
        <div
          style={{
            fontSize: 30,
            letterSpacing: 6,
            color: "#60a5fa",
            marginBottom: 28,
          }}
        >
          WORKZEN HR
        </div>
        <div
          style={{
            fontSize: 68,
            lineHeight: 1.1,
            fontWeight: 700,
            color: "#ffffff",
            maxWidth: 980,
          }}
        >
          HR, payroll and people ops in one platform
        </div>
        <div
          style={{
            fontSize: 30,
            color: "#93c5fd",
            marginTop: 32,
          }}
        >
          Employees · Attendance · Leave · Payroll · Recruitment · Performance
        </div>
      </div>
    ),
    {
      ...size,
    },
  );
}
