-- Seed 6 tenants across 4 different DB engines (PostgreSQL, MySQL, CockroachDB, Oracle)

INSERT INTO tenant_config (tenant_id, db_url, db_username, db_password, db_driver, db_dialect, status, rp_id, rp_name, max_pool_size)
VALUES
  -- PostgreSQL
  ('client_alpha', 'jdbc:postgresql://localhost:5432/client_alpha', 'trustauth', 'trustauth',
   'org.postgresql.Driver', 'org.hibernate.dialect.PostgreSQLDialect', 'ACTIVE', 'alpha.trustauth.dev', 'Alpha Corp', 5),
  ('client_beta', 'jdbc:postgresql://localhost:5432/client_beta', 'trustauth', 'trustauth',
   'org.postgresql.Driver', 'org.hibernate.dialect.PostgreSQLDialect', 'ACTIVE', 'beta.trustauth.dev', 'Beta LLC', 5),

  -- MySQL
  ('client_gamma', 'jdbc:mysql://localhost:3306/client_gamma', 'trustauth', 'trustauth',
   'com.mysql.cj.jdbc.Driver', 'org.hibernate.dialect.MySQLDialect', 'ACTIVE', 'gamma.trustauth.dev', 'Gamma Inc', 5),
  ('client_delta', 'jdbc:mysql://localhost:3306/client_delta', 'trustauth', 'trustauth',
   'com.mysql.cj.jdbc.Driver', 'org.hibernate.dialect.MySQLDialect', 'ACTIVE', 'delta.trustauth.dev', 'Delta Systems', 5),

  -- CockroachDB (uses PostgreSQL driver + CockroachDialect)
  ('client_omega', 'jdbc:postgresql://localhost:26257/client_omega', 'trustauth', 'trustauth',
   'org.postgresql.Driver', 'org.hibernate.dialect.CockroachDialect', 'ACTIVE', 'omega.trustauth.dev', 'Omega Global', 5),

  -- Oracle
  ('client_sigma', 'jdbc:oracle:thin:@localhost:1521/FREEPDB1', 'trustauth', 'trustauth',
   'oracle.jdbc.OracleDriver', 'org.hibernate.dialect.OracleDialect', 'ACTIVE', 'sigma.trustauth.dev', 'Sigma Oracle Corp', 5);
