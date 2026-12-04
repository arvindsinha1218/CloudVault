-- Launch plans (blueprint §3). Prices are proposed launch prices in paise, excluding GST.
-- Entitlements live here and are enforced by backend policy services, never the frontend.
INSERT INTO plans (code, name, audience, price_paise, billing_period, storage_limit_bytes, max_users, max_file_bytes,
                   max_share_links, password_links, version_days, trash_days, team_folders, audit_logs, priority_support,
                   monthly_download_bytes, sort_order, custom_pricing) VALUES
 ('FREE',             'Free',             'PERSONAL',        0, 'MONTHLY',     5368709120,  1,   268435456,   10, false,   7,  7, false, 'NONE',     false,    10737418240, 1, false),
 ('PERSONAL',         'Personal',         'PERSONAL',    19900, 'MONTHLY',    26843545600,  1,  2147483648,  100, true,   30, 30, false, 'BASIC',    false,    53687091200, 2, false),
 ('PERSONAL_PLUS',    'Personal Plus',    'PERSONAL',    49900, 'MONTHLY',   107374182400,  1,  5368709120,  250, true,   30, 30, false, 'BASIC',    false,   214748364800, 3, false),
 ('FAMILY',           'Family',           'PERSONAL',   249900, 'MONTHLY',   536870912000,  5,  5368709120,  500, true,   90, 60, true,  'BASIC',    false,  1073741824000, 4, false),
 ('BUSINESS_STARTER', 'Business Starter', 'BUSINESS',   299900, 'MONTHLY',   536870912000,  5, 10737418240, 1000, true,  180, 90, true,  'ADVANCED', true,   1073741824000, 5, false),
 ('BUSINESS_PRO',     'Business Pro',     'BUSINESS',   699900, 'MONTHLY',  1099511627776, 10, 10737418240, 2500, true,  180, 90, true,  'ADVANCED', true,   2199023255552, 6, false),
 ('BUSINESS_PREMIUM', 'Business Premium', 'BUSINESS',  2499900, 'MONTHLY',  5497558138880, 25, 21474836480, 10000, true, 180, 90, true,  'ADVANCED', true,  10995116277760, 7, false),
 ('ENTERPRISE',       'Enterprise',       'BUSINESS',        0, 'CUSTOM',  10995116277760, 100, 53687091200, 100000, true, 365, 90, true, 'ADVANCED', true,  21990232555520, 8, true);
