-- One interval per weekday. closes_at <= opens_at means the pitch closes on the next day,
-- equal values mean it stays open for 24 hours. No row means the pitch is closed that day.
CREATE TABLE pitch_opening_hours (
    pitch_id    BIGINT      NOT NULL REFERENCES pitches (id) ON DELETE CASCADE,
    day_of_week VARCHAR(10) NOT NULL,
    opens_at    TIME        NOT NULL,
    closes_at   TIME        NOT NULL,
    PRIMARY KEY (pitch_id, day_of_week),
    CONSTRAINT ck_opening_hours_day CHECK (day_of_week IN
        ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'))
);
