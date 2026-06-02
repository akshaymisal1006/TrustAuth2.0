ALTER TABLE login_history ADD (
    country_code VARCHAR2(2),
    city VARCHAR2(100),
    latitude NUMBER(10,6),
    longitude NUMBER(10,6)
);
