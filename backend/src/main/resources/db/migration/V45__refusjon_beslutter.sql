SET LOCAL lock_timeout = '3s';

ALTER TABLE refusjonskrav
    ADD COLUMN beslutter_ident              TEXT,
    ADD COLUMN beslutter_navn               TEXT,
    ADD COLUMN beslutter_tildeling_event_id BIGINT,
    ADD CONSTRAINT chk_refusjonskrav_beslutter
        CHECK ((beslutter_ident IS NULL) = (beslutter_navn IS NULL)),
    ADD CONSTRAINT chk_refusjonskrav_status
        CHECK (status IN ('MOTTATT', 'KONTROLLERT', 'NY_INNSENDING_KREVES', 'TIL_BESLUTNING', 'GODKJENT'));

CREATE TABLE forelopig_refusjonsvurdering
(
    id                BIGSERIAL PRIMARY KEY,
    refusjonskrav_id  UUID        NOT NULL REFERENCES refusjonskrav (id) ON DELETE CASCADE,
    versjon           INT         NOT NULL,
    event_id          BIGINT      NOT NULL UNIQUE,
    utfall            TEXT        NOT NULL,
    godkjent_belop    BIGINT      NOT NULL,
    begrunnelse_arbeidsgiver TEXT,
    innstilt_av_ident TEXT        NOT NULL,
    innstilt_av_navn  TEXT        NOT NULL,
    sendt_tidspunkt   TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_forelopig_refusjonsvurdering_versjon UNIQUE (refusjonskrav_id, versjon),
    CONSTRAINT chk_forelopig_refusjonsvurdering_utfall CHECK (utfall IN ('GODKJENN', 'GODKJENN_REDUSERT')),
    CONSTRAINT chk_forelopig_refusjonsvurdering_begrunnelse
        CHECK ((utfall = 'GODKJENN' AND begrunnelse_arbeidsgiver IS NULL)
            OR (utfall = 'GODKJENN_REDUSERT' AND begrunnelse_arbeidsgiver IS NOT NULL
                AND char_length(trim(begrunnelse_arbeidsgiver)) BETWEEN 1 AND 4000)),
    CONSTRAINT chk_forelopig_refusjonsvurdering_belop CHECK (godkjent_belop > 0)
);

CREATE TABLE refusjonsvedtak
(
    id                              BIGSERIAL PRIMARY KEY,
    refusjonskrav_id                UUID        NOT NULL UNIQUE REFERENCES refusjonskrav (id) ON DELETE CASCADE,
    forelopig_refusjonsvurdering_id BIGINT      NOT NULL REFERENCES forelopig_refusjonsvurdering (id) ON DELETE CASCADE,
    utfall                          TEXT        NOT NULL,
    godkjent_belop                  BIGINT      NOT NULL,
    fattet_av_ident                 TEXT        NOT NULL,
    fattet_av_navn                  TEXT        NOT NULL,
    fattet_tidspunkt                TIMESTAMPTZ NOT NULL,
    event_id                        BIGINT      NOT NULL UNIQUE,
    CONSTRAINT chk_refusjonsvedtak_utfall CHECK (utfall IN ('GODKJENN', 'GODKJENN_REDUSERT')),
    CONSTRAINT chk_refusjonsvedtak_belop CHECK (godkjent_belop > 0)
);

CREATE INDEX idx_refusjonsvedtak_vurdering ON refusjonsvedtak (forelopig_refusjonsvurdering_id);

CREATE TABLE refusjon_retur
(
    id                              BIGSERIAL PRIMARY KEY,
    refusjonskrav_id                UUID        NOT NULL REFERENCES refusjonskrav (id) ON DELETE CASCADE,
    forelopig_refusjonsvurdering_id BIGINT      NOT NULL REFERENCES forelopig_refusjonsvurdering (id) ON DELETE CASCADE,
    returnert_av_ident              TEXT        NOT NULL,
    returnert_av_navn               TEXT        NOT NULL,
    aarsaker                        TEXT[]      NOT NULL,
    forklaring                      TEXT        NOT NULL,
    event_id                        BIGINT      NOT NULL UNIQUE,
    opprettet                       TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_refusjon_retur_aarsaker
        CHECK (cardinality(aarsaker) >= 1
            AND aarsaker <@ ARRAY ['FEIL_REGELFORSTAELSE', 'FEIL_FAKTA', 'ANNET']::TEXT[]),
    CONSTRAINT chk_refusjon_retur_forklaring CHECK (char_length(forklaring) BETWEEN 1 AND 1000)
);

CREATE INDEX idx_refusjon_retur_krav ON refusjon_retur (refusjonskrav_id, opprettet DESC, id DESC);
CREATE INDEX idx_refusjon_retur_vurdering ON refusjon_retur (forelopig_refusjonsvurdering_id);
