-- Custom plans must declare their own module bundle instead of implicitly
-- unlocking every module. Existing rows start with an empty bundle, which the
-- runtime resolves to core-only (fail safe) until the platform sets modules.
ALTER TABLE "plan" ADD COLUMN "modules" TEXT NOT NULL DEFAULT '[]';
