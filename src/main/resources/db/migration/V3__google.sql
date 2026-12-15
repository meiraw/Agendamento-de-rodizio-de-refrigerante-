ALTER TABLE conta ADD COLUMN IF NOT EXISTS google_sub text;
CREATE UNIQUE INDEX IF NOT EXISTS conta_google_sub ON conta(google_sub) WHERE google_sub IS NOT NULL;
