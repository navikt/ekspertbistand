-- Refusjonsbeløp lagres i hele kroner, som resten av domenet.
-- Se specifications/belop_hele_kroner.md. Data finnes bare i dev.
-- Rollback krever en ny migrering som gir kolonnene gammelt navn og type og ganger beløpene med 100.
SET LOCAL lock_timeout = '3s';

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM refusjonskrav WHERE belop_ore % 100 <> 0)
        OR EXISTS (SELECT 1 FROM forelopig_refusjonsvurdering WHERE godkjent_belop % 100 <> 0)
        OR EXISTS (SELECT 1 FROM refusjonsvedtak WHERE godkjent_belop % 100 <> 0) THEN
        RAISE EXCEPTION 'Refusjonsbeløp med øre kan ikke gjøres om til hele kroner';
    END IF;
END $$;

ALTER TABLE refusjonskrav RENAME COLUMN belop_ore TO belop;
ALTER TABLE refusjonskrav
    ALTER COLUMN belop TYPE INT USING (belop / 100)::INT;
ALTER TABLE forelopig_refusjonsvurdering
    ALTER COLUMN godkjent_belop TYPE INT USING (godkjent_belop / 100)::INT;
ALTER TABLE refusjonsvedtak
    ALTER COLUMN godkjent_belop TYPE INT USING (godkjent_belop / 100)::INT;
