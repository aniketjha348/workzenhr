export { otpStore, type OtpRecord } from "./otp/store"
export { maskIdentifier, getOtpStoreKey, detectOtpChannel } from "./otp/helpers"
export type { UserLookupResult } from "./otp/helpers"
export { findUserByIdentifier, sendOtp, verifyOtp } from "./otp/service"