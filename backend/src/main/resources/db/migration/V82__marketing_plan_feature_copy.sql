-- Marketing plan-copy cleanup: the employee cap is already rendered under
-- each plan price, so the checklist bullets that repeated it become real
-- feature bullets instead. Only the exact old bullet is replaced; an
-- operator-edited feature list is left untouched if it no longer contains it.
-- The frontend fallback catalog mirrors the same copy.

update plans
   set features = replace(features, '"Up to 10 employees"', '"Core HR records"'),
       updated_at = now()
 where key = 'starter'
   and features like '%"Up to 10 employees"%';

update plans
   set features = replace(features, '"Up to 500 employees"', '"Department-level permissions"'),
       updated_at = now()
 where key = 'business'
   and features like '%"Up to 500 employees"%';

update plans
   set features = replace(features, '"Unlimited employees"', '"Custom employee tiers"'),
       updated_at = now()
 where key = 'enterprise'
   and features like '%"Unlimited employees"%';
