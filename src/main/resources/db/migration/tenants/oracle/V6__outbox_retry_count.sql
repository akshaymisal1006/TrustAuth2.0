ALTER TABLE outbox_events ADD (retry_count NUMBER(10) DEFAULT 0 NOT NULL);
