SET LOCAL lock_timeout = '3s';

CREATE TABLE sak_faktura
(
    id                  BIGSERIAL PRIMARY KEY,
    sak_id              UUID        NOT NULL REFERENCES sak (sak_id) ON DELETE CASCADE,
    refusjonsvedtak_id  BIGINT      NOT NULL UNIQUE REFERENCES refusjonsvedtak (id) ON DELETE CASCADE,
    bestillingsnummer   TEXT        NOT NULL,
    fakturanummer       TEXT        NOT NULL UNIQUE,
    belop               INTEGER     NOT NULL CHECK (belop > 0),
    periode_fra         DATE        NOT NULL,
    periode_til         DATE        NOT NULL,
    gjor_opp_bestilling BOOLEAN     NOT NULL,
    event_id            BIGINT      NOT NULL,
    opprettet           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_sak_faktura_sak ON sak_faktura (sak_id);
