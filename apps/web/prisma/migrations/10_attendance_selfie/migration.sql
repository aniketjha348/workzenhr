-- Selfie punch: store the punch photo path on the attendance record.
ALTER TABLE "attendance_record" ADD COLUMN "selfie_path" TEXT;
