-- Deltakelser til tiltakshistorikken hos Team Valp. Se specifications/tiltakshistorikk_deltakelser.md.

CREATE TABLE tiltakshistorikk_deltakelse
(
    sak_id       UUID        PRIMARY KEY REFERENCES sak (sak_id) ON DELETE CASCADE,
    status       TEXT        NOT NULL,
    start_dato   DATE        NOT NULL,
    slutt_dato   DATE        NOT NULL,
    melding_json JSONB       NOT NULL,
    oppdatert    TIMESTAMPTZ NOT NULL
);

CREATE INDEX tiltakshistorikk_deltakelse_aktiv ON tiltakshistorikk_deltakelse (status)
    WHERE status IN ('KLAR_FOR_OPPSTART', 'GJENNOMFORES');

-- Ingen fremmednøkkel til sak: tombstonen må overleve at saken slettes. NULL i melding_json er tombstone.
CREATE TABLE tiltakshistorikk_outbox
(
    id           BIGSERIAL PRIMARY KEY,
    sak_id       UUID        NOT NULL,
    melding_json JSONB,
    status       TEXT        NOT NULL DEFAULT 'PENDING',
    attempts     INT         NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX tiltakshistorikk_outbox_status_id ON tiltakshistorikk_outbox (status, id);
CREATE INDEX tiltakshistorikk_outbox_sak_id ON tiltakshistorikk_outbox (sak_id);
