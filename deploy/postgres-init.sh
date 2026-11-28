#!/bin/sh
# Roda uma vez, quando o volume do banco é criado. Cada serviço tem usuário próprio:
# o core-bank é dono do banco e do schema core; o sentinel só enxerga o schema sentinel.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v core_password="$CORE_DB_PASSWORD" -v sentinel_password="$SENTINEL_DB_PASSWORD" <<'SQL'
CREATE ROLE lastro_core LOGIN PASSWORD :'core_password';
CREATE ROLE lastro_sentinel LOGIN PASSWORD :'sentinel_password';
CREATE DATABASE lastro OWNER lastro_core;
SQL

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname lastro <<'SQL'
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA sentinel AUTHORIZATION lastro_sentinel;
SQL
