ALTER TABLE fido2_credentials ADD (
    device_name  VARCHAR2(100),
    transports   VARCHAR2(100),
    is_passkey   NUMBER(1) DEFAULT 0 NOT NULL,
    last_used_at TIMESTAMP WITH TIME ZONE
);
