-- status leads both indexes instead of being a partial-index predicate: the status arrives as a bind
-- parameter, and a generic plan cannot prove that a parameter matches a partial-index condition.
CREATE INDEX ix_pitches_status_name ON pitches (status, name, id);
CREATE INDEX ix_pitches_status_price ON pitches (status, price_per_hour, id);
