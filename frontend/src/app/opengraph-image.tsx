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
            display: "flex",
            alignItems: "center",
            gap: 20,
            marginBottom: 32,
          }}
        >
          <div
            style={{
              width: 64,
              height: 64,
              borderRadius: 18,
              background: "linear-gradient(135deg, #2563eb 0%, #4f46e5 100%)",
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
              border: "2px solid rgba(255,255,255,0.18)",
            }}
          >
            <svg width="38" height="38" viewBox="0 0 32 32" fill="none">
              <circle cx="16" cy="8.6" r="1.8" fill="#ffffff" fillOpacity="0.92" />
              <path
                d="M7.2 11.2L11.2 22.4L16 14L20.8 22.4L24.8 11.2"
                stroke="#ffffff"
                strokeWidth="2.8"
                strokeLinecap="round"
                strokeLinejoin="round"
              />
            </svg>
          </div>
          <div
            style={{
              fontSize: 30,
              fontWeight: 700,
              letterSpacing: 6,
              color: "#60a5fa",
            }}
          >
            WORKZEN HR
          </div>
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
