-- TrustAuth | Phase 4
-- Transactional Outbox Pattern for guaranteed Kafka delivery (Oracle)

CREATE TABLE outbox_events (
    id RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    topic VARCHAR2(100) NOT NULL,
    partition_key VARCHAR2(100),
    payload JSON NOT NULL,
    status VARCHAR2(20) DEFAULT 'PENDING' NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_outbox_status_created ON outbox_events(status, created_at);
