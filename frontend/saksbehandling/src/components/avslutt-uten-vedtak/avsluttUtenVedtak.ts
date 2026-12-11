import type { AvsluttUtenVedtakArsak } from "../../hooks/useSak";

type Tekster = {
  menyvalg: string;
  varselStatus: "warning" | "error";
  varselTittel: string;
  varselInnhold: string;
  feltSuffiks: string;
  sendKnapp: string;
  visningstittel: (navn: string, dato: string) => string;
  kvitteringTittel: string;
  kvitteringTekst: string;
  beslutning: string;
};

/** Tekstene fra Figma-skissene, se `specifications/soknad_trukket_og_avvist.md`. */
export const AVSLUTT_UTEN_VEDTAK_TEKSTER: Record<AvsluttUtenVedtakArsak, Tekster> = {
  SOKNAD_TRUKKET: {
    menyvalg: "Søknad trukket tilbake",
    varselStatus: "warning",
    varselTittel: "Søknaden er trukket tilbake",
    varselInnhold:
      "Arbeidsgiver eller deltaker har tatt kontakt med Nav og ønsker å trekke søknaden.",
    feltSuffiks: "tilpass informasjonen",
    sendKnapp: "Registrer søknaden som trukket tilbake",
    visningstittel: (navn, dato) => `Søknaden er registrert som trukket tilbake av ${navn} ${dato}`,
    kvitteringTittel: "Søknaden er trukket tilbake",
    kvitteringTekst: "Arbeidsgiver og deltaker vil få varsel om registreringen",
    beslutning: "Trekke søknad",
  },
  SOKNAD_AVVIST: {
    menyvalg: "Avvis søknad",
    varselStatus: "error",
    varselTittel: "Avvis søknaden",
    varselInnhold:
      "Når søknaden ikke skulle vært sendt inn, for eksempel fordi nødvendige forutsetninger for søknad ikke er oppfylt. Arbeidsgiver får ikke klagerett.",
    feltSuffiks: "tilpass begrunnelse",
    sendKnapp: "Avvis søknad",
    visningstittel: (navn, dato) => `Søknaden avvist av ${navn} ${dato}`,
    kvitteringTittel: "Søknad avvist",
    kvitteringTekst: "Arbeidsgiver og deltaker vil få varsel om beslutningen",
    beslutning: "Avvise søknad",
  },
};

/** Rekkefølgen i menyen, som i skissen. */
export const AVSLUTT_UTEN_VEDTAK_ARSAKER: AvsluttUtenVedtakArsak[] = [
  "SOKNAD_AVVIST",
  "SOKNAD_TRUKKET",
];

export const feltLabel = (arsak: AvsluttUtenVedtakArsak, mottaker: "deltaker" | "arbeidsgiver") =>
  `${mottaker === "deltaker" ? "Deltaker" : "Arbeidsgiver"} - ${AVSLUTT_UTEN_VEDTAK_TEKSTER[arsak].feltSuffiks}`;

export const feltBeskrivelse = (mottaker: "deltaker" | "arbeidsgiver") =>
  `Teksten blir synlig i brevet til ${mottaker}.`;
