-- Gate on proven mail delivery: an owner whose verification mail could not be
-- sent is not locked out of the workspace they just created. Existing rows
-- default to false (unlock once); the flag is monotonic afterwards.
alter table tenant_user
    add column email_verification_delivered boolean not null default false;
