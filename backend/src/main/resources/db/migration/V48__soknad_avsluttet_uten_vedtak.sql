-- Søknader som saksbehandler har trukket eller avvist før vedtak. Én rad per sak.
-- Tekstene kan ha helseopplysninger. Se specifications/soknad_trukket_og_avvist.md.

CREATE TABLE soknad_avsluttet_uten_vedtak
(
    sak_id             UUID        PRIMARY KEY REFERENCES sak (sak_id) ON DELETE CASCADE,
    arsak              TEXT        NOT NULL CHECK (arsak IN ('SOKNAD_TRUKKET', 'SOKNAD_AVVIST')),
    tekst_deltaker     TEXT        NOT NULL,
    tekst_arbeidsgiver TEXT        NOT NULL,
    avsluttet_av_ident TEXT        NOT NULL,
    avsluttet_av_navn  TEXT        NOT NULL,
    tidspunkt          TIMESTAMPTZ NOT NULL
);
