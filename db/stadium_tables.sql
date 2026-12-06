BEGIN;

CREATE TABLE fan_preference (
    preference_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    first_name VARCHAR(100) NOT NULL CHECK (btrim(first_name) <> ''),
    last_name VARCHAR(100) NOT NULL CHECK (btrim(last_name) <> ''),
    email VARCHAR(254) NOT NULL CHECK (btrim(email) <> ''),
    phone VARCHAR(30) NOT NULL CHECK (btrim(phone) <> ''),
    occupation_code VARCHAR(3) NOT NULL
        CHECK (occupation_code IN ('STU', 'EDU', 'MLT', 'OTH')),
    preferred_stand VARCHAR(5) NOT NULL
        CHECK (preferred_stand IN ('EAST', 'WEST', 'SOUTH', 'NORTH')),
    reservation_time TIMESTAMP(3) WITHOUT TIME ZONE NOT NULL
);

CREATE UNIQUE INDEX uq_fan_preference_name
    ON fan_preference (
        lower(btrim(first_name)),
        lower(btrim(last_name))
    );

CREATE TABLE reward_result (
    preference_id BIGINT PRIMARY KEY
        REFERENCES fan_preference(preference_id) ON DELETE CASCADE,
    seat_number VARCHAR(4) NOT NULL UNIQUE
        CHECK (btrim(seat_number) <> '')
);

CREATE VIEW preference_counts AS
SELECT s.stand_position,
       COUNT(p.preference_id) AS number_of_preferred_seats
FROM (VALUES ('EAST'), ('WEST'), ('SOUTH'), ('NORTH'))
     AS s(stand_position)
LEFT JOIN fan_preference p
    ON p.preferred_stand = s.stand_position
GROUP BY s.stand_position;

COMMIT;

SELECT *
FROM preference_counts
ORDER BY CASE stand_position
    WHEN 'EAST' THEN 1
    WHEN 'WEST' THEN 2
    WHEN 'SOUTH' THEN 3
    WHEN 'NORTH' THEN 4
END;