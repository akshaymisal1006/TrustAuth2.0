ALTER TABLE login_history
    ADD COLUMN country_code VARCHAR(2),
    ADD COLUMN city VARCHAR(100),
    ADD COLUMN latitude DOUBLE,
    ADD COLUMN longitude DOUBLE;
