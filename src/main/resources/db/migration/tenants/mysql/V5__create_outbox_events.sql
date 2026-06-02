-- Outbox events table (MySQL)
CREATE TABLE outbox_events (
    id CHAR(36) PRIMARY KEY DEFAULT (UUID()),
    topic VARCHAR(100) NOT NULL,
    partition_key VARCHAR(100),
    payload JSON NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMP NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_outbox_status_created ON outbox_events(status, created_at);
