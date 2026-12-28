-- The primary key is what makes repeated deliveries of one event harmless.
CREATE TABLE notifications (
    event_id   UUID        PRIMARY KEY,
    chat_id    BIGINT      NOT NULL,
    status     VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_notifications_status CHECK (status IN ('SENT', 'UNDELIVERABLE'))
);
