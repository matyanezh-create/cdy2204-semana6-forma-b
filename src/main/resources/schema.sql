CREATE TABLE IF NOT EXISTS tickets (
  id UUID PRIMARY KEY,
  owner_id VARCHAR(255) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  holder VARCHAR(120) NOT NULL,
  seat VARCHAR(32) NOT NULL,
  status VARCHAR(12) NOT NULL CHECK (status IN ('RESERVADO', 'VENDIDO')),
  price BIGINT NOT NULL CHECK (price > 0),
  revision BIGINT NOT NULL,
  uploaded_revision BIGINT,
  UNIQUE (event_id, seat)
);
CREATE INDEX IF NOT EXISTS tickets_owner ON tickets(owner_id);

