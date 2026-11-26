-- Leave balance write path: HR adjustments/encashment and carry-forward caps.
ALTER TABLE "leave_balance" ADD COLUMN "adjustment" DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE "leave_type" ADD COLUMN "carry_forward_cap" DOUBLE PRECISION NOT NULL DEFAULT 0;
