\getenv app_db_password APP_DB_PASSWORD

CREATE ROLE app_runtime
    LOGIN
    PASSWORD :'app_db_password'
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOBYPASSRLS;

ALTER DATABASE appointments OWNER TO app_runtime;
ALTER SCHEMA public OWNER TO app_runtime;
GRANT CONNECT ON DATABASE appointments TO app_runtime;
GRANT USAGE, CREATE ON SCHEMA public TO app_runtime;

