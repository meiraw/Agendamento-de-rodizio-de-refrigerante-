CREATE TABLE IF NOT EXISTS conta (
 id uuid PRIMARY KEY,
 pessoa uuid UNIQUE REFERENCES pessoas_model(id),
 email varchar(254) UNIQUE NOT NULL,
 senha text NOT NULL,
 perfil text NOT NULL CHECK ((perfil='ADMIN' AND pessoa IS NULL) OR (perfil='USER' AND pessoa IS NOT NULL)),
 ativa boolean NOT NULL DEFAULT true,
 versao bigint NOT NULL DEFAULT 0,
 reset_hash text UNIQUE,
 reset_ate timestamptz
);
CREATE TABLE IF NOT EXISTS convite (
 id uuid PRIMARY KEY,
 pessoa uuid NOT NULL REFERENCES pessoas_model(id) ON DELETE CASCADE,
 email varchar(254) NOT NULL,
 administrador uuid NOT NULL REFERENCES conta(id),
 token_hash text UNIQUE NOT NULL,
 criado timestamptz NOT NULL DEFAULT now(),
 expira timestamptz NOT NULL,
 cancelado timestamptz,
 usado timestamptz,
 codigo_hash text,
 codigo_ate timestamptz,
 CHECK (cancelado IS NULL OR usado IS NULL)
);
CREATE UNIQUE INDEX IF NOT EXISTS convite_aberto ON convite(pessoa) WHERE cancelado IS NULL AND usado IS NULL;
CREATE INDEX IF NOT EXISTS convite_pessoa ON convite(pessoa, criado DESC);
