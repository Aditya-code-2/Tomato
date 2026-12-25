-- =====================================================================
-- Tomato Live — Live Riders, Customers & Admin Accounts Seed
-- Idempotent (safe to run multiple times via INSERT IGNORE)
-- Contains: 15 Riders, 5 Customers, 1 Admin
-- Default Dev/Demo Password for seeded accounts: Tomato@123
-- (BCrypt strength 12 — CHANGE passwords before real public launch!)
-- =====================================================================

-- 1. Rider Users (15)
INSERT IGNORE INTO users (id, email, phone, password_hash, role, status) VALUES
  ('40000000-0000-4000-8000-000000000001', 'rider1.cp@tomato.live',  '+919822000001', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000002', 'rider2.cp@tomato.live',  '+919822000002', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000003', 'rider3.cp@tomato.live',  '+919822000003', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000004', 'rider4.cp@tomato.live',  '+919822000004', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000005', 'rider5.cp@tomato.live',  '+919822000005', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000006', 'rider6.kb@tomato.live',  '+919822000006', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000007', 'rider7.kb@tomato.live',  '+919822000007', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000008', 'rider8.kb@tomato.live',  '+919822000008', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000009', 'rider9.sx@tomato.live',  '+919822000009', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000010', 'rider10.sx@tomato.live', '+919822000010', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000011', 'rider11.hk@tomato.live', '+919822000011', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000012', 'rider12.hk@tomato.live', '+919822000012', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000013', 'rider13.km@tomato.live', '+919822000013', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000014', 'rider14.km@tomato.live', '+919822000014', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE'),
  ('40000000-0000-4000-8000-000000000015', 'rider15.cp@tomato.live', '+919822000015', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'RIDER', 'ACTIVE');

-- 2. Rider Profiles (capacity 2, spread across Delhi NCR; go ONLINE automatically on first GPS ping)
INSERT IGNORE INTO riders (id, user_id, full_name, capacity, active_deliveries, reserved_offers, availability, last_known_lat, last_known_lng, last_seen_at) VALUES
  ('50000000-0000-4000-8000-000000000001', '40000000-0000-4000-8000-000000000001', 'Vikram Singh (CP)',      2, 0, 0, 'OFFLINE', 28.631500, 77.216700, NOW()),
  ('50000000-0000-4000-8000-000000000002', '40000000-0000-4000-8000-000000000002', 'Rohit Verma (CP)',       2, 0, 0, 'OFFLINE', 28.633100, 77.220500, NOW()),
  ('50000000-0000-4000-8000-000000000003', '40000000-0000-4000-8000-000000000003', 'Arjun Mehta (CP)',       2, 0, 0, 'OFFLINE', 28.628200, 77.218900, NOW()),
  ('50000000-0000-4000-8000-000000000004', '40000000-0000-4000-8000-000000000004', 'Deepak Yadav (CP)',      2, 0, 0, 'OFFLINE', 28.630900, 77.223400, NOW()),
  ('50000000-0000-4000-8000-000000000005', '40000000-0000-4000-8000-000000000005', 'Karan Chauhan (CP)',     2, 0, 0, 'OFFLINE', 28.627100, 77.214800, NOW()),
  ('50000000-0000-4000-8000-000000000006', '40000000-0000-4000-8000-000000000006', 'Suresh Kumar (KB)',      2, 0, 0, 'OFFLINE', 28.651200, 77.191400, NOW()),
  ('50000000-0000-4000-8000-000000000007', '40000000-0000-4000-8000-000000000007', 'Amit Tiwari (KB)',       2, 0, 0, 'OFFLINE', 28.653400, 77.189200, NOW()),
  ('50000000-0000-4000-8000-000000000008', '40000000-0000-4000-8000-000000000008', 'Manoj Sharma (KB)',      2, 0, 0, 'OFFLINE', 28.649800, 77.193100, NOW()),
  ('50000000-0000-4000-8000-000000000009', '40000000-0000-4000-8000-000000000009', 'Rakesh Nair (SX)',       2, 0, 0, 'OFFLINE', 28.567400, 77.221500, NOW()),
  ('50000000-0000-4000-8000-000000000010', '40000000-0000-4000-8000-000000000010', 'Imran Khan (SX)',        2, 0, 0, 'OFFLINE', 28.569500, 77.219400, NOW()),
  ('50000000-0000-4000-8000-000000000011', '40000000-0000-4000-8000-000000000011', 'Nikhil Joshi (HK)',      2, 0, 0, 'OFFLINE', 28.554200, 77.195200, NOW()),
  ('50000000-0000-4000-8000-000000000012', '40000000-0000-4000-8000-000000000012', 'Pradeep Rawat (HK)',     2, 0, 0, 'OFFLINE', 28.552100, 77.193500, NOW()),
  ('50000000-0000-4000-8000-000000000013', '40000000-0000-4000-8000-000000000013', 'Sahil Kapoor (KM)',      2, 0, 0, 'OFFLINE', 28.600800, 77.226400, NOW()),
  ('50000000-0000-4000-8000-000000000014', '40000000-0000-4000-8000-000000000014', 'Vivek Pandey (KM)',      2, 0, 0, 'OFFLINE', 28.599300, 77.228100, NOW()),
  ('50000000-0000-4000-8000-000000000015', '40000000-0000-4000-8000-000000000015', 'Harshvardhan Dubey (CP)',2, 0, 0, 'OFFLINE', 28.634500, 77.217200, NOW());

-- 3. Customer Users (5)
INSERT IGNORE INTO users (id, email, phone, password_hash, role, status) VALUES
  ('60000000-0000-4000-8000-000000000001', 'customer1.cp@tomato.live', '+919833000001', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'CUSTOMER', 'ACTIVE'),
  ('60000000-0000-4000-8000-000000000002', 'customer2.kb@tomato.live', '+919833000002', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'CUSTOMER', 'ACTIVE'),
  ('60000000-0000-4000-8000-000000000003', 'customer3.sx@tomato.live', '+919833000003', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'CUSTOMER', 'ACTIVE'),
  ('60000000-0000-4000-8000-000000000004', 'customer4.hk@tomato.live', '+919833000004', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'CUSTOMER', 'ACTIVE'),
  ('60000000-0000-4000-8000-000000000005', 'customer5.km@tomato.live', '+919833000005', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'CUSTOMER', 'ACTIVE');

-- 4. Customer Profiles (5)
INSERT IGNORE INTO customers (id, user_id, full_name, default_address, default_lat, default_lng) VALUES
  ('70000000-0000-4000-8000-000000000001', '60000000-0000-4000-8000-000000000001', 'Aarav Sharma',  'B-12, Inner Circle, Connaught Place, New Delhi', 28.631800, 77.219200),
  ('70000000-0000-4000-8000-000000000002', '60000000-0000-4000-8000-000000000002', 'Priya Nair',    '18/4, Karol Bagh, New Delhi',                    28.651800, 77.190700),
  ('70000000-0000-4000-8000-000000000003', '60000000-0000-4000-8000-000000000003', 'Rohan Malhotra','E-21, South Extension Part 2, New Delhi',        28.568500, 77.220200),
  ('70000000-0000-4000-8000-000000000004', '60000000-0000-4000-8000-000000000004', 'Ananya Gupta',  'H-7, Hauz Khas Enclave, New Delhi',              28.553800, 77.195000),
  ('70000000-0000-4000-8000-000000000005', '60000000-0000-4000-8000-000000000005', 'Kabir Verma',   '22, Golf Links near Khan Market, New Delhi',     28.600400, 77.226800);

-- 5. Admin Account (1)
INSERT IGNORE INTO users (id, email, phone, password_hash, role, status) VALUES
  ('80000000-0000-4000-8000-000000000001', 'admin@tomato.live', '+919844000001', '$2a$12$aLp0TEKxKtQPOiaDcwr2yuv/.KM4gMs1pdbWCwlmepsbdxSA2JnJm', 'ADMIN', 'ACTIVE');
