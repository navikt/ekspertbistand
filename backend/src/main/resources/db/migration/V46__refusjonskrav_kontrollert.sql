SET LOCAL lock_timeout = '3s';

ALTER TABLE refusjonskrav
    DROP CONSTRAINT chk_refusjonskrav_status,
    ADD CONSTRAINT chk_refusjonskrav_status
        CHECK (status IN ('MOTTATT', 'KONTROLLERT', 'NY_INNSENDING_KREVES', 'TIL_BESLUTNING', 'GODKJENT'));
