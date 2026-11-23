# WorkZen Mobile (Employee Self-Service App)

Modern, cross-platform Mobile ESS app for WorkZen HRMS built with **React Native** & **Expo SDK 52**.

---

## 📱 Features

1. **Passwordless OTP Sign-In**:
   - Log in using registered **Mobile Phone Number** (SMS OTP) or **Work Email**.
   - Auto-resolves company workspace tenant.

2. **Geo-Fenced GPS Attendance**:
   - One-tap Check-In and Check-Out.
   - Captures high-accuracy device GPS coordinates (`latitude`, `longitude`, `accuracy`).
   - Late arrival detection and real-time punch clock timer.

3. **Leave Management**:
   - Real-time leave balance breakdown: Paid Leaves (PL), Casual Leaves (CL), Sick Leaves (SL).
   - Instant leave request modal with date picker and reason.
   - Status tracking: Pending, Approved, Rejected.

4. **Salary & Payslips**:
   - Monthly net pay card with statutory breakdown.
   - EPF (12%), ESIC (0.75%), Professional Tax (PT), and TDS deductions.
   - One-tap PDF payslip download.

5. **Profile & Statutory Details**:
   - Employee ID, Designation, Department, Date of Joining.
   - Statutory compliance records: Universal Account Number (UAN), ESIC IP Number, PAN Card.
   - Verified Bank Account details (Bank Name, Account Number, IFSC).

---

## 🚀 Getting Started

### Prerequisites
- Node.js 20+ or Bun runtime
- Expo Go mobile application installed on your Android or iOS device

### Installation & Launch

```bash
# Navigate to mobile app directory
cd apps/mobile

# Install dependencies
npm install
# or: bun install

# Start the Expo development server
npx expo start
```

### Running on Device
1. Open the **Expo Go** app on your physical phone (or Android Studio emulator / iOS simulator).
2. Scan the terminal QR code to load the app with live fast-refresh.

---

## ⚙️ Configuration & API Connection

By default, `src/lib/api.ts` connects to the local Next.js Web backend:
```ts
const DEFAULT_BASE_URL = "http://localhost:3000/api/v1"
```

For physical device testing on the same Wi-Fi network, point to your local machine's IP (e.g. `http://192.168.1.X:3000/api/v1`) or production:
```ts
const DEFAULT_BASE_URL = "https://workzenhr.in/api/v1"
```

---

## 📂 Architecture

```text
apps/mobile/
├── App.tsx                    # Root component with Tab Navigation & Session state
├── app.json                   # Expo configuration & device permissions (GPS, Camera)
├── package.json               # Expo & React Native dependencies
└── src/
    ├── lib/
    │   └── api.ts             # Typed REST API client (OTP, Attendance, Leaves, Payslips)
    └── screens/
        ├── LoginScreen.tsx    # OTP & Password authentication screen
        ├── HomeScreen.tsx     # Dashboard & GPS punch clock
        ├── AttendanceScreen.tsx # Monthly calendar & punch history
        ├── LeavesScreen.tsx   # Leave balances & application form
        ├── PayslipsScreen.tsx # Monthly salary slips & deductions
        └── ProfileScreen.tsx  # Employee details & statutory numbers
```
