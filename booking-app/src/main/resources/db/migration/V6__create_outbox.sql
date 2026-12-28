ALTER TABLE users ADD COLUMN telegram_chat_id BIGINT;

-- Written in the same transaction as the booking change, so an event exists if and only if the change does.
CREATE TABLE outbox_events (
    id           UUID        PRIMARY KEY,
    position     BIGINT      GENERATED ALWAYS AS IDENTITY,
    routing_key  VARCHAR(50) NOT NULL,
    payload      JSONB       NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ
);

CREATE INDEX ix_outbox_events_unpublished ON outbox_events (position) WHERE published_at IS NULL;
CREATE INDEX ix_outbox_events_published_at ON outbox_events (published_at) WHERE published_at IS NOT NULL;
