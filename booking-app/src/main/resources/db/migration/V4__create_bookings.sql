-- Lets a GiST index compare the scalar pitch_id with "=" next to the range operator "&&".
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE bookings (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    pitch_id            BIGINT         NOT NULL REFERENCES pitches (id),
    player_id           BIGINT         NOT NULL REFERENCES users (id),
    start_at            TIMESTAMPTZ    NOT NULL,
    end_at              TIMESTAMPTZ    NOT NULL,
    status              VARCHAR(20)    NOT NULL,
    total_price         NUMERIC(10, 2) NOT NULL,
    expires_at          TIMESTAMPTZ    NOT NULL,
    idempotency_key     VARCHAR(100),
    cancelled_by        VARCHAR(20),
    cancellation_reason VARCHAR(500),
    created_at          TIMESTAMPTZ    NOT NULL,
    CONSTRAINT ck_bookings_range CHECK (start_at < end_at),
    CONSTRAINT ck_bookings_status CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT ck_bookings_cancelled_by CHECK (cancelled_by IN ('PLAYER', 'OWNER')),
    CONSTRAINT uq_bookings_player_idempotency_key UNIQUE (player_id, idempotency_key),
    CONSTRAINT ex_bookings_no_overlap EXCLUDE USING gist (
        pitch_id WITH =,
        tstzrange(start_at, end_at, '[)') WITH &&
    ) WHERE (status IN ('PENDING', 'CONFIRMED'))
);

CREATE INDEX ix_bookings_player ON bookings (player_id, start_at);
CREATE INDEX ix_bookings_pitch ON bookings (pitch_id, start_at);
CREATE INDEX ix_bookings_pending_expiration ON bookings (expires_at) WHERE status = 'PENDING';
