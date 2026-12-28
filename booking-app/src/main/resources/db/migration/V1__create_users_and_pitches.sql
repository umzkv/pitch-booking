CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    blocked       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT ck_users_role CHECK (role IN ('PLAYER', 'OWNER', 'ADMIN'))
);

CREATE TABLE pitches (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_id         BIGINT         NOT NULL REFERENCES users (id),
    name             VARCHAR(120)   NOT NULL,
    description      VARCHAR(2000),
    address          VARCHAR(255)   NOT NULL,
    surface_type     VARCHAR(30)    NOT NULL,
    price_per_hour   NUMERIC(10, 2) NOT NULL,
    time_zone        VARCHAR(64)    NOT NULL DEFAULT 'Asia/Bishkek',
    status           VARCHAR(20)    NOT NULL,
    rejection_reason VARCHAR(500),
    version          BIGINT         NOT NULL,
    created_at       TIMESTAMPTZ    NOT NULL,
    CONSTRAINT ck_pitches_price_positive CHECK (price_per_hour > 0),
    CONSTRAINT ck_pitches_surface_type CHECK (surface_type IN ('ARTIFICIAL_GRASS', 'NATURAL_GRASS', 'INDOOR')),
    CONSTRAINT ck_pitches_status CHECK (status IN ('PENDING_REVIEW', 'APPROVED', 'REJECTED'))
);

CREATE INDEX ix_pitches_owner_id ON pitches (owner_id);
