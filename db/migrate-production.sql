\set ON_ERROR_STOP on
BEGIN;
-- Serializa a execução dos scripts de esquema em PostgreSQL.
SELECT pg_advisory_xact_lock(1279345233, 1);
CREATE TABLE IF NOT EXISTS la_coca_schema_version (
    version varchar(80) PRIMARY KEY,
    applied_at timestamptz NOT NULL DEFAULT now()
);
\ir ../src/main/resources/db/migration/V1__confirmacao_pagamento.sql
INSERT INTO la_coca_schema_version(version) VALUES ('V1__confirmacao_pagamento') ON CONFLICT DO NOTHING;
\ir ../src/main/resources/db/migration/V2__acesso.sql
INSERT INTO la_coca_schema_version(version) VALUES ('V2__acesso') ON CONFLICT DO NOTHING;
\ir ../src/main/resources/db/migration/V3__google.sql
INSERT INTO la_coca_schema_version(version) VALUES ('V3__google') ON CONFLICT DO NOTHING;
COMMIT;
