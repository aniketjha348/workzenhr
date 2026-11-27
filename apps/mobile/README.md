# `apps/mobile` — WorkZenHR employee app

Expo SDK 52 / React Native 0.76 client for employees. It is an ESS client, not a
second frontend: there is no admin, payroll or recruitment surface. Package name
`@workzen/mobile`; app identity `in.workzenhr.mobile` ("WorkZen HR").

## What it does

| Screen | Capability |
|---|---|
| Login | Two tabs: **OTP** (email or phone, channel auto-detected by the server) and **password**. Both take a workspace slug |
| Home | Today's punch state, punch in/out with GPS fix and optional selfie, stats, quick actions, announcements, profile header |
| Attendance | Monthly calendar and punch history |
| Leaves | Balances by type, request form, status of past requests |
| Payslips | Month list, net pay and statutory breakdown, PDF open/download |
| Profile | Employee, department, designation, joining date, UAN/PAN/ESI, bank details |

## Auth, and why it differs from the web app

React Native has no cookie jar, so the session cannot ride an `httpOnly` cookie.
The client:

1. Sends `x-workzen-client: mobile` on every request. The login and OTP-verify
   endpoints then include the session token in the response body.
2. Stores that token with `expo-secure-store` (Keychain / Keystore), not
   AsyncStorage.
3. Sends `Authorization: Bearer <token>` on subsequent requests. The server accepts
   bearer credentials only when no `Origin` header is present — a browser context
   with a bearer token is rejected with `401 BEARER_NOT_ALLOWED`, and a cookie that
   disagrees with the bearer is `401 CREDENTIAL_CONFLICT`.
4. Clears the token and returns to login on any `401`.

## Workspace resolution

The user types the workspace slug. In production the client then targets the
tenant's own origin, `https://{slug}.{root}` (root from `EXPO_PUBLIC_ROOT_DOMAIN`,
default `workzenhr.in`), because the server resolves the tenant from the real
`Host` header and ignores the virtual-host header outside development.

Localhost and emulator origins cannot carry a subdomain, so development keeps the
`x-workzenhr-host: {slug}.{root}` header transport instead. `workspaceOrigin()`
encodes exactly that rule.

## Configuration

| Variable | Purpose | Default |
|---|---|---|
| `EXPO_PUBLIC_API_URL` | API origin override (must be HTTPS outside dev) | Android emulator `http://10.0.2.2:3000`; iOS/simulator `http://localhost:3000`; production `https://{root}` |
| `EXPO_PUBLIC_ROOT_DOMAIN` | Root domain used to build tenant origins | `workzenhr.in` |

Requests time out after 15 s. For a physical device on the same network, point
`EXPO_PUBLIC_API_URL` at the machine's LAN IP, or use a tunnel.

## Running it

```bash
cd apps/mobile
bun install            # or npm install
npx expo start         # or: bun run start
npx expo start --android
npx expo start --ios
bun run typecheck      # tsc --noEmit
```

Scan the QR code with Expo Go, or press `a`/`i` for an emulator. The web target
(`expo start --web`) exists but is not a supported surface: `expo-secure-store`
has no web implementation.

## Permissions

Declared in `app.json` and requested at use time:

- **Camera** — selfie capture for attendance verification.
- **Location (fine/coarse)** — geofenced punch. The server computes haversine
  distance against the workspace geofence (`radiusMeters`, 25–20000) and rejects a
  punch outside it.

If a workspace enables `requireSelfiePunch`, a punch without a selfie is rejected
server-side with `422 SELFIE_REQUIRED` — the client cannot bypass it by skipping the
camera.

## Layout

```
App.tsx                 # tab navigation + session bootstrap
app.json                # Expo config, permissions, bundle/package ids
src/lib/api.ts          # typed API client: auth, attendance, leave, payslips
src/lib/session-storage.ts  # expo-secure-store wrapper
src/screens/LoginScreen.tsx # tabs + step machine (screen composed from login/*)
src/screens/login/       # brand header, mode switcher, workspace input, otp/password forms
src/screens/HomeScreen.tsx  # dashboard shell (composed from home/*)
src/screens/home/        # punch card, stats, quick actions, announcements
src/screens/AttendanceScreen.tsx, LeavesScreen.tsx, PayslipsScreen.tsx, ProfileScreen.tsx
```

## Notes

- No test suite in this package; the API behaviour it depends on is covered by
  `apps/web/tests/` (including `wave2-audit-fixes.test.ts`, which asserts the mobile
  payslip fields, subdomain targeting and restore-after-validation behaviour).
- The web app remains the source of truth for permissions and plan gating: a mobile
  session sees only what the same role and plan allow on the web.
