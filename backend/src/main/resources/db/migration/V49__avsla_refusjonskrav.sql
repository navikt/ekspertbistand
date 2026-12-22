-- Etter nye eventtyper eller AVSLAA krever rollback en kompatibel backend, ikke nedmigrering.
SET LOCAL lock_timeout = '3s';

ALTER TABLE refusjonskrav DROP CONSTRAINT chk_refusjonskrav_status;
ALTER TABLE refusjonskrav ADD CONSTRAINT chk_refusjonskrav_status
    CHECK (status IN ('MOTTATT', 'KONTROLLERT', 'NY_INNSENDING_KREVES', 'TIL_BESLUTNING', 'GODKJENT', 'AVSLATT'));

ALTER TABLE forelopig_refusjonsvurdering
    DROP CONSTRAINT chk_forelopig_refusjonsvurdering_utfall,
    DROP CONSTRAINT chk_forelopig_refusjonsvurdering_begrunnelse,
    DROP CONSTRAINT chk_forelopig_refusjonsvurdering_belop,
    ADD CONSTRAINT chk_forelopig_refusjonsvurdering_utfall
        CHECK (utfall IN ('GODKJENN', 'GODKJENN_REDUSERT', 'AVSLAA')),
    ADD CONSTRAINT chk_forelopig_refusjonsvurdering_begrunnelse
        CHECK ((utfall = 'GODKJENN' AND begrunnelse_arbeidsgiver IS NULL)
            OR (utfall IN ('GODKJENN_REDUSERT', 'AVSLAA') AND begrunnelse_arbeidsgiver IS NOT NULL
                AND char_length(trim(begrunnelse_arbeidsgiver)) BETWEEN 1 AND 4000)),
    ADD CONSTRAINT chk_forelopig_refusjonsvurdering_belop
        CHECK ((utfall = 'AVSLAA' AND godkjent_belop = 0)
            OR (utfall IN ('GODKJENN', 'GODKJENN_REDUSERT') AND godkjent_belop > 0));

ALTER TABLE refusjonsvedtak
    DROP CONSTRAINT chk_refusjonsvedtak_utfall,
    DROP CONSTRAINT chk_refusjonsvedtak_belop,
    ADD CONSTRAINT chk_refusjonsvedtak_utfall CHECK (utfall IN ('GODKJENN', 'GODKJENN_REDUSERT', 'AVSLAA')),
    ADD CONSTRAINT chk_refusjonsvedtak_belop
        CHECK ((utfall = 'AVSLAA' AND godkjent_belop = 0)
            OR (utfall IN ('GODKJENN', 'GODKJENN_REDUSERT') AND godkjent_belop > 0));

CREATE TABLE refusjon_forhandsvarsel (
    id UUID PRIMARY KEY,
    refusjonskrav_id UUID NOT NULL UNIQUE REFERENCES refusjonskrav(id) ON DELETE CASCADE,
    bestilling_event_id BIGINT NOT NULL UNIQUE,
    status TEXT NOT NULL CHECK (status IN ('BESTILT', 'SENDT', 'FEILET')),
    brev JSONB NOT NULL,
    pdf BYTEA,
    sendt_tidspunkt TIMESTAMPTZ,
    svarfrist DATE,
    stengt_tidspunkt TIMESTAMPTZ,
    journalpost_id TEXT,
    dokument_info_id TEXT,
    varslet BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((status = 'SENDT' AND pdf IS NOT NULL AND sendt_tidspunkt IS NOT NULL AND svarfrist IS NOT NULL)
        OR (status <> 'SENDT' AND pdf IS NULL AND sendt_tidspunkt IS NULL AND svarfrist IS NULL))
);

CREATE TABLE refusjon_forhandsvarsel_svar (
    id UUID PRIMARY KEY,
    forhandsvarsel_id UUID NOT NULL UNIQUE REFERENCES refusjon_forhandsvarsel(id) ON DELETE CASCADE,
    tekst TEXT NOT NULL CHECK (char_length(trim(tekst)) BETWEEN 1 AND 4000),
    innsendt_tidspunkt TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE refusjon_vurdering_sending (
    event_id BIGINT PRIMARY KEY,
    refusjonskrav_id UUID NOT NULL REFERENCES refusjonskrav(id) ON DELETE CASCADE,
    status TEXT NOT NULL CHECK (status IN ('VENTER', 'LAGRET', 'AVVIST')),
    tidspunkt TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_refusjon_vurdering_sending_krav ON refusjon_vurdering_sending (refusjonskrav_id);
CREATE UNIQUE INDEX idx_refusjon_vurdering_sending_venter
    ON refusjon_vurdering_sending (refusjonskrav_id) WHERE status = 'VENTER';

ALTER TABLE vedlegg
    ADD COLUMN forhandsvarsel_svar_id UUID REFERENCES refusjon_forhandsvarsel_svar(id) ON DELETE CASCADE,
    DROP CONSTRAINT chk_vedlegg_eier,
    ADD CONSTRAINT chk_vedlegg_eier CHECK (
        (type = 'REFUSJONSDOKUMENTASJON' AND refusjonskrav_id IS NOT NULL AND sluttrapport_id IS NULL AND forhandsvarsel_svar_id IS NULL)
        OR (type = 'SLUTTRAPPORT' AND sluttrapport_id IS NOT NULL AND refusjonskrav_id IS NULL AND forhandsvarsel_svar_id IS NULL)
        OR (type = 'FORHANDSVARSEL_SVAR' AND forhandsvarsel_svar_id IS NOT NULL AND refusjonskrav_id IS NULL AND sluttrapport_id IS NULL)
    );

CREATE FUNCTION oppdater_refusjon_endringstidspunkt() RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER refusjon_forhandsvarsel_endret BEFORE UPDATE ON refusjon_forhandsvarsel
    FOR EACH ROW EXECUTE FUNCTION oppdater_refusjon_endringstidspunkt();
CREATE TRIGGER refusjon_forhandsvarsel_svar_endret BEFORE UPDATE ON refusjon_forhandsvarsel_svar
    FOR EACH ROW EXECUTE FUNCTION oppdater_refusjon_endringstidspunkt();
CREATE TRIGGER refusjon_vurdering_sending_endret BEFORE UPDATE ON refusjon_vurdering_sending
    FOR EACH ROW EXECUTE FUNCTION oppdater_refusjon_endringstidspunkt();
