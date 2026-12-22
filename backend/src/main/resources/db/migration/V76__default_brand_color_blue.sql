-- =============================================================================
-- WorkZenHR -- V76: migrate legacy default emerald brand_color to ERP Blue
-- =============================================================================
-- Only updates tenants still carrying the old hardcoded default (#059669 /
-- #047f59). Custom brand colors chosen by tenants remain untouched.

update tenant
set brand_color = '#2563EB'
where lower(brand_color) in ('#059669', '#047f59');
