-- 2000 approved pitches with opening hours. Safe to run repeatedly.
INSERT INTO users (email, password_hash, full_name, role, created_at)
VALUES ('load-test-owner@example.com', 'login-disabled', 'Load Test Owner', 'OWNER', now())
ON CONFLICT (email) DO NOTHING;

INSERT INTO pitches (owner_id, name, description, address, surface_type, price_per_hour, status, version, created_at)
SELECT u.id, 'Load pitch ' || i, repeat('Description ', 10), 'Bishkek, street ' || i,
       (ARRAY ['ARTIFICIAL_GRASS', 'NATURAL_GRASS', 'INDOOR'])[1 + i % 3], 1000 + (i * 37) % 3000, 'APPROVED', 0, now()
FROM users u, generate_series(1, 2000) i
WHERE u.email = 'load-test-owner@example.com'
  AND NOT EXISTS (SELECT 1 FROM pitches WHERE name = 'Load pitch 1');

INSERT INTO pitch_opening_hours (pitch_id, day_of_week, opens_at, closes_at)
SELECT p.id, d, '08:00', '02:00'
FROM pitches p,
     unnest(ARRAY ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']) d
WHERE p.name LIKE 'Load pitch %'
ON CONFLICT DO NOTHING;

ANALYZE pitches, pitch_opening_hours;
