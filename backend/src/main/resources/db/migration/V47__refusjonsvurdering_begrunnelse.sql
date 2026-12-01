SET LOCAL lock_timeout = '3s';

ALTER TABLE forelopig_refusjonsvurdering
    ADD COLUMN begrunnelse_arbeidsgiver TEXT,
    DROP CONSTRAINT chk_forelopig_refusjonsvurdering_utfall,
    ADD CONSTRAINT chk_forelopig_refusjonsvurdering_utfall
        CHECK (utfall IN ('GODKJENN', 'GODKJENN_REDUSERT')),
    ADD CONSTRAINT chk_forelopig_refusjonsvurdering_begrunnelse
        CHECK ((utfall = 'GODKJENN' AND begrunnelse_arbeidsgiver IS NULL)
            OR (utfall = 'GODKJENN_REDUSERT' AND begrunnelse_arbeidsgiver IS NOT NULL
                AND char_length(trim(begrunnelse_arbeidsgiver)) BETWEEN 1 AND 4000));

ALTER TABLE refusjonsvedtak
    DROP CONSTRAINT chk_refusjonsvedtak_utfall,
    ADD CONSTRAINT chk_refusjonsvedtak_utfall
        CHECK (utfall IN ('GODKJENN', 'GODKJENN_REDUSERT'));
