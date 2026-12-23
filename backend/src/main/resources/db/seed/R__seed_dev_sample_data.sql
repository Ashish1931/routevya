-- ============================================================================
-- Routevya Development-Only Sample Data (MySQL 8.4 Repeatable Seed)
-- Loaded ONLY when SPRING_PROFILES_ACTIVE=dev via application-dev.yml.
-- NEVER loaded in production. All operators, vehicles, schedules, and fares
-- are clearly fictitious sample records (is_sample = TRUE).
-- Uses MySQL 8.4 row-alias / derived-table syntax (zero deprecated VALUES()).
-- ============================================================================

INSERT INTO cities (code, name, state, is_active) VALUES
    ('PNQ', 'Pune', 'Maharashtra', TRUE),
    ('BOM', 'Mumbai', 'Maharashtra', TRUE),
    ('GOI', 'Goa', 'Goa', TRUE),
    ('BLR', 'Bengaluru', 'Karnataka', TRUE)
AS new_row
ON DUPLICATE KEY UPDATE
    name = new_row.name,
    state = new_row.state,
    is_active = new_row.is_active;

INSERT INTO bus_operators (code, name, support_note, is_sample) VALUES
    ('SAMPLE_OP_DEMO_EXP', 'Routevya Demo Express', 'Fictitious operator for local development only', TRUE),
    ('SAMPLE_OP_WEST_COACH', 'Sample Western Coach', 'Fictitious operator for local development only', TRUE)
AS new_row
ON DUPLICATE KEY UPDATE
    name = new_row.name,
    support_note = new_row.support_note,
    is_sample = TRUE;

INSERT INTO buses (operator_id, registration_code, model_name, bus_type, total_seats, amenities_json, is_sample)
SELECT * FROM (
    SELECT o.id AS operator_id,
           'SAMPLE-BUS-001' AS registration_code,
           'Demo AC Sleeper Coach' AS model_name,
           'AC_SLEEPER' AS bus_type,
           8 AS total_seats,
           '["AC","Reading Light","Charging Point"]' AS amenities_json,
           TRUE AS is_sample
    FROM bus_operators o WHERE o.code = 'SAMPLE_OP_DEMO_EXP'
) AS new_row
ON DUPLICATE KEY UPDATE
    model_name = new_row.model_name,
    bus_type = new_row.bus_type,
    total_seats = new_row.total_seats,
    amenities_json = new_row.amenities_json,
    is_sample = TRUE;

INSERT INTO buses (operator_id, registration_code, model_name, bus_type, total_seats, amenities_json, is_sample)
SELECT * FROM (
    SELECT o.id AS operator_id,
           'SAMPLE-BUS-002' AS registration_code,
           'Demo AC Seater Coach' AS model_name,
           'AC_SEATER' AS bus_type,
           8 AS total_seats,
           '["AC","Charging Point","Water Bottle (Sample)"]' AS amenities_json,
           TRUE AS is_sample
    FROM bus_operators o WHERE o.code = 'SAMPLE_OP_WEST_COACH'
) AS new_row
ON DUPLICATE KEY UPDATE
    model_name = new_row.model_name,
    bus_type = new_row.bus_type,
    total_seats = new_row.total_seats,
    amenities_json = new_row.amenities_json,
    is_sample = TRUE;

-- Routes (Pune-Mumbai, Mumbai-Pune, Pune-Goa, Pune-Bengaluru)
INSERT INTO bus_routes (origin_city_id, destination_city_id, approx_distance_km, approx_duration_minutes, is_active, is_sample)
SELECT * FROM (
    SELECT c1.id AS origin_city_id, c2.id AS destination_city_id, 150 AS approx_distance_km, 210 AS approx_duration_minutes, TRUE AS is_active, TRUE AS is_sample
    FROM cities c1 JOIN cities c2 ON c1.code = 'PNQ' AND c2.code = 'BOM'
    UNION ALL
    SELECT c1.id, c2.id, 150, 210, TRUE, TRUE
    FROM cities c1 JOIN cities c2 ON c1.code = 'BOM' AND c2.code = 'PNQ'
    UNION ALL
    SELECT c1.id, c2.id, 450, 600, TRUE, TRUE
    FROM cities c1 JOIN cities c2 ON c1.code = 'PNQ' AND c2.code = 'GOI'
    UNION ALL
    SELECT c1.id, c2.id, 840, 900, TRUE, TRUE
    FROM cities c1 JOIN cities c2 ON c1.code = 'PNQ' AND c2.code = 'BLR'
) AS new_row
ON DUPLICATE KEY UPDATE
    approx_distance_km = new_row.approx_distance_km,
    approx_duration_minutes = new_row.approx_duration_minutes,
    is_sample = TRUE;

-- Seat layout for SAMPLE-BUS-001 (8 sleeper berths across LOWER/UPPER)
INSERT INTO seats (bus_id, seat_code, deck, seat_type, row_num, col_num)
SELECT * FROM (
    SELECT b.id AS bus_id, s.seat_code, s.deck, 'SLEEPER' AS seat_type, s.row_num, s.col_num
    FROM buses b
    CROSS JOIN (
        SELECT 'L1' AS seat_code, 'LOWER' AS deck, 1 AS row_num, 1 AS col_num
        UNION ALL SELECT 'L2', 'LOWER', 1, 2
        UNION ALL SELECT 'L3', 'LOWER', 2, 1
        UNION ALL SELECT 'L4', 'LOWER', 2, 2
        UNION ALL SELECT 'U1', 'UPPER', 1, 1
        UNION ALL SELECT 'U2', 'UPPER', 1, 2
        UNION ALL SELECT 'U3', 'UPPER', 2, 1
        UNION ALL SELECT 'U4', 'UPPER', 2, 2
    ) s
    WHERE b.registration_code = 'SAMPLE-BUS-001'
) AS new_row
ON DUPLICATE KEY UPDATE
    deck = new_row.deck,
    seat_type = new_row.seat_type,
    row_num = new_row.row_num,
    col_num = new_row.col_num;

-- Seat layout for SAMPLE-BUS-002 (8 seater seats on LOWER deck)
INSERT INTO seats (bus_id, seat_code, deck, seat_type, row_num, col_num)
SELECT * FROM (
    SELECT b.id AS bus_id, s.seat_code, 'LOWER' AS deck, 'SEATER' AS seat_type, s.row_num, s.col_num
    FROM buses b
    CROSS JOIN (
        SELECT '1A' AS seat_code, 1 AS row_num, 1 AS col_num
        UNION ALL SELECT '1B', 1, 2
        UNION ALL SELECT '1C', 1, 3
        UNION ALL SELECT '1D', 1, 4
        UNION ALL SELECT '2A', 2, 1
        UNION ALL SELECT '2B', 2, 2
        UNION ALL SELECT '2C', 2, 3
        UNION ALL SELECT '2D', 2, 4
    ) s
    WHERE b.registration_code = 'SAMPLE-BUS-002'
) AS new_row
ON DUPLICATE KEY UPDATE
    deck = new_row.deck,
    seat_type = new_row.seat_type,
    row_num = new_row.row_num,
    col_num = new_row.col_num;

-- Sample schedules (explicit UTC DATETIME(3) corresponding to IST service_date; illustrative only)
INSERT INTO bus_schedules (route_id, bus_id, service_date, departure_at_utc, arrival_at_utc, base_fare_inr, status, is_sample)
SELECT * FROM (
    SELECT r.id AS route_id,
           b.id AS bus_id,
           DATE('2026-12-28') AS service_date,
           TIMESTAMP('2026-12-28 01:30:00.000') AS departure_at_utc,
           TIMESTAMP('2026-12-28 05:00:00.000') AS arrival_at_utc,
           699.00 AS base_fare_inr,
           'SCHEDULED' AS status,
           TRUE AS is_sample
    FROM bus_routes r
    JOIN cities o ON r.origin_city_id = o.id AND o.code = 'PNQ'
    JOIN cities d ON r.destination_city_id = d.id AND d.code = 'BOM'
    JOIN buses b ON b.registration_code = 'SAMPLE-BUS-001'
    UNION ALL
    SELECT r.id, b.id, DATE('2026-12-28'), TIMESTAMP('2026-12-28 03:00:00.000'), TIMESTAMP('2026-12-28 06:30:00.000'), 499.00, 'SCHEDULED', TRUE
    FROM bus_routes r
    JOIN cities o ON r.origin_city_id = o.id AND o.code = 'PNQ'
    JOIN cities d ON r.destination_city_id = d.id AND d.code = 'BOM'
    JOIN buses b ON b.registration_code = 'SAMPLE-BUS-002'
    UNION ALL
    SELECT r.id, b.id, DATE('2026-12-28'), TIMESTAMP('2026-12-28 16:30:00.000'), TIMESTAMP('2026-12-29 02:30:00.000'), 1199.00, 'SCHEDULED', TRUE
    FROM bus_routes r
    JOIN cities o ON r.origin_city_id = o.id AND o.code = 'PNQ'
    JOIN cities d ON r.destination_city_id = d.id AND d.code = 'GOI'
    JOIN buses b ON b.registration_code = 'SAMPLE-BUS-001'
) AS new_row
ON DUPLICATE KEY UPDATE
    service_date = new_row.service_date,
    arrival_at_utc = new_row.arrival_at_utc,
    base_fare_inr = new_row.base_fare_inr,
    status = new_row.status,
    is_sample = TRUE;
