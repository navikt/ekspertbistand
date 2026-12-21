-- Tømmer dev-databasen og beholder sekvensene. Se «Tømme dev-databasen» i backend/README.md.
-- Bare for dev-gcp. Kjør aldri mot prod.
--
-- saksnummer_seq må fortsette der den var: saksnummer inngår i bestillings- og fakturanummer mot
-- OeBS, og et gjenbrukt saksnummer gir et bestillingsnummer OeBS allerede har. TRUNCATE uten
-- RESTART IDENTITY nullstiller ingen sekvenser. flyway_schema_history beholdes, så Flyway ikke
-- prøver å migrere skjemaet på nytt.
DO
$$
    DECLARE
        saksnummer_for BIGINT;
        saksnummer_etter BIGINT;
        tabeller TEXT;
    BEGIN
        SELECT last_value INTO STRICT saksnummer_for FROM saksnummer_seq;

        SELECT string_agg(format('%I.%I', schemaname, tablename), ', ')
        INTO tabeller
        FROM pg_tables
        WHERE schemaname = current_schema()
          AND tablename <> 'flyway_schema_history';

        EXECUTE 'TRUNCATE TABLE ' || tabeller || ' CONTINUE IDENTITY CASCADE';

        SELECT last_value INTO STRICT saksnummer_etter FROM saksnummer_seq;
        IF saksnummer_etter < saksnummer_for THEN
            RAISE EXCEPTION 'saksnummer_seq gikk tilbake fra % til %', saksnummer_for, saksnummer_etter;
        END IF;
        RAISE NOTICE 'Tømte tabellene. saksnummer_seq står på %', saksnummer_etter;
    END
$$;
