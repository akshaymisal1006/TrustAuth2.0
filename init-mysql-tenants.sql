CREATE DATABASE IF NOT EXISTS client_gamma;
CREATE DATABASE IF NOT EXISTS client_delta;
GRANT ALL PRIVILEGES ON client_gamma.* TO 'trustauth'@'%';
GRANT ALL PRIVILEGES ON client_delta.* TO 'trustauth'@'%';
FLUSH PRIVILEGES;
