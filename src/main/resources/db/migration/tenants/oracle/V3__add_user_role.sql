-- Add user role column (Oracle)
ALTER TABLE users ADD role VARCHAR2(20) DEFAULT 'USER' NOT NULL;
