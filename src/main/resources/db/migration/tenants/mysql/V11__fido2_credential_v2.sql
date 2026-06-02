ALTER TABLE fido2_credentials
    ADD COLUMN device_name   VARCHAR(100),
    ADD COLUMN transports    VARCHAR(100),
    ADD COLUMN is_passkey    BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN last_used_at  DATETIME(6);
