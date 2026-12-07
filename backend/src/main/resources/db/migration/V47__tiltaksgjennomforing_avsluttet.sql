-- Saker der tiltaksgjennomføringen er avsluttet. Primærnøkkelen gir én TiltaksgjennomforingAvsluttet per sak.
-- Se specifications/tiltaksgjennomforing_avsluttet.md.

CREATE TABLE tiltaksgjennomforing_avsluttet
(
    sak_id    UUID        PRIMARY KEY REFERENCES sak (sak_id) ON DELETE CASCADE,
    arsak     TEXT        NOT NULL,
    tidspunkt TIMESTAMPTZ NOT NULL
);
