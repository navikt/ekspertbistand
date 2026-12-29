import { http, HttpResponse } from "msw";
import { createEmptyInputs, type SoknadInputs } from "../features/soknad/schema";
import { ensureIsoDateString } from "../utils/date";
import type { Organisasjon } from "@navikt/virksomhetsvelger";
import {
  EKSPERTBISTAND_API_PATH,
  EKSPERTBISTAND_EREG_ADRESSE_PATH,
  EKSPERTBISTAND_EREG_ORGANISASJON_PATH,
  EKSPERTBISTAND_EREG_ORGANISASJONER_PATH,
  EKSPERTBISTAND_KONTONUMMER_PATH,
  EKSPERTBISTAND_ORGANISASJONER_PATH,
  EKSPERTBISTAND_TILSKUDDSBREV_HTML_PATH,
  SESSION_URL,
} from "../utils/constants";

const MOCK_MAKS_ANTALL_VEDLEGG = 5;
const MOCK_MAKS_VEDLEGG_STORRELSE_BYTES = 10 * 1024 * 1024;
const MOCK_MAKS_SATS_GYLDIG_FRA = "2026-01-01";
const MOCK_MAKS_SATS_BELOP = 24900;
const MOCK_REFUSJON_MAKS_BELOP = 24900;

const sluttrapportStore = new Map<
  string,
  {
    filnavn: string;
    opprettet: string;
    storrelse: number;
    status: "MOTTATT" | "BEKREFTET" | "NY_INNSENDING_KREVES";
    vurdertTidspunkt: string | null;
    begrunnelse: string | null;
  }
>();

type MockRefusjonVedlegg = { id: string; filnavn: string; storrelse: number; innhold: Uint8Array };
const refusjonStore = new Map<
  string,
  {
    refusjonskravId: string;
    belopKroner: number;
    status: "MOTTATT" | "NY_INNSENDING_KREVES" | "GODKJENT" | "AVSLATT";
    vurdertTidspunkt: string | null;
    begrunnelse: string | null;
    opprettet: string;
    kontonummer: string | null;
    vedlegg: MockRefusjonVedlegg[];
  }
>();

const organisasjoner: Organisasjon[] = [
  {
    orgnr: "123456789",
    navn: "Eksempel Bedrift AS",
    underenheter: [
      { orgnr: "123456780", navn: "Eksempel Bedrift AS Avd. Oslo", underenheter: [] },
      {
        orgnr: "123456781",
        navn: "Eksempel Bedrift AS Avd. Bergen",
        underenheter: [],
      },
    ],
  },
  {
    orgnr: "987654321",
    navn: "Testfirma Norge AS",
    underenheter: [],
  },
  {
    orgnr: "111222333",
    navn: "Demo Solutions AS",
    underenheter: [],
  },
  {
    orgnr: "444555666",
    navn: "Navn & Co AS",
    underenheter: [],
  },
];

const eregAdresser: Record<string, string> = {
  "123456789": "Testveien 1, 0557 Oslo",
  "123456780": "Storgata 12, 0155 Oslo",
  "123456781": "Bryggen 5, 5003 Bergen",
  "987654321": "Eksempelveien 2, 7010 Trondheim",
  "111222333": "Demogata 3, 5003 Bergen",
  "444555666": "Mockveien 4, 2317 Hamar",
};

// Kontonummer per virksomhet. Virksomheter uten oppføring (f.eks. 987654321)
// mangler registrert kontonummer, slik at "kontonummer mangler"-flyten kan testes.
const kontonumre: Record<string, string> = {
  "123456789": "12345678901",
};

const eregOrganisasjoner: { organisasjonsnummer: string; navn: string }[] = [
  { organisasjonsnummer: "910825226", navn: "Ekspert & Co AS" },
  { organisasjonsnummer: "915933149", navn: "Ekspertpartner Norge AS" },
  { organisasjonsnummer: "912998960", navn: "Fysio Ekspertene ANS" },
  { organisasjonsnummer: "811076732", navn: "Psykolog Ekspert Ola Nordmann" },
  { organisasjonsnummer: "923609016", navn: "Arbeidshelse og Ergonomi AS" },
  { organisasjonsnummer: "998877665", navn: "Bedriftshelsetjenesten Vest AS" },
  { organisasjonsnummer: "889955332", navn: "Karriere og Kompetanse AS" },
  { organisasjonsnummer: "976543210", navn: "Nordic Ergoterapi AS" },
  { organisasjonsnummer: "934567891", navn: "Oslo Arbeidspsykologi AS" },
  { organisasjonsnummer: "812345678", navn: "Tilrettelegging og Trivsel ANS" },
  // Oppslaget av denne feiler ved PATCH, så feilvisningen kan testes i mocken.
  { organisasjonsnummer: "999999999", navn: "Oppslaget feiler AS" },
];

export const MOCK_EREG_FEIL_ORGNR = "999999999";

const DRAFT_CACHE_NAME = "mock-soknad-draft";
const DRAFT_CACHE_URL = "/mock/soknad/draft";

let draft: SoknadInputs | null = null;

const loadDraft = async (): Promise<SoknadInputs | null> => {
  if (typeof caches === "undefined") return draft;

  try {
    const cache = await caches.open(DRAFT_CACHE_NAME);
    const cached = await cache.match(DRAFT_CACHE_URL);
    if (!cached) return draft;
    draft = (await cached.json()) as SoknadInputs;
  } catch {
    // Ignore cache errors; rely on in-memory data.
  }
  return draft;
};

const persistDraftLocal = async (value: SoknadInputs | null) => {
  draft = value;
  if (typeof caches === "undefined") return;

  try {
    const cache = await caches.open(DRAFT_CACHE_NAME);
    if (value) {
      await cache.put(
        DRAFT_CACHE_URL,
        new Response(JSON.stringify(value), {
          headers: { "Content-Type": "application/json" },
        })
      );
    } else {
      await cache.delete(DRAFT_CACHE_URL);
    }
  } catch {
    // Ignore cache errors; in-memory data already updated.
  }
};

type SkjemaStatus = "utkast" | "innsendt";

type MockSkjema = {
  id: string;
  status: SkjemaStatus;
  data: SoknadInputs;
  opprettetAv: string;
  opprettetTidspunkt: string;
  innsendtTidspunkt?: string;
  deltakerBekreftet?: boolean;
  beslutning?: {
    status: string;
    tidspunkt?: string;
  };
};

const MOCK_BRUKER = "01819010001";
const skjemaStore = new Map<string, MockSkjema>();

const randomId = () => crypto.randomUUID();
const nowIso = () => new Date().toISOString();
const deepCopy = <T>(value: T): T => {
  if (value === undefined || value === null) {
    return value;
  }
  return JSON.parse(JSON.stringify(value)) as T;
};

// Shallow merge helper that ignores undefined values to keep existing data intact.
const mergeShallow = <T extends Record<string, unknown>>(base: T, update?: Partial<T>): T =>
  ({
    ...base,
    ...Object.fromEntries(Object.entries(update ?? {}).filter(([, val]) => val !== undefined)),
  }) as T;

const mergeInputs = (
  base: Partial<SoknadInputs> | undefined,
  update: Partial<SoknadInputs>
): SoknadInputs => {
  const b = (base as SoknadInputs | undefined) ?? createEmptyInputs();

  const virksomhet = mergeShallow(b.virksomhet, update.virksomhet);
  const kontaktperson = mergeShallow(b.virksomhet.kontaktperson, update.virksomhet?.kontaktperson);
  const behovForBistand = mergeShallow(b.behovForBistand, update.behovForBistand);

  return {
    virksomhet: { ...virksomhet, kontaktperson },
    ansatt: mergeShallow(b.ansatt, update.ansatt),
    ekspert: mergeShallow(b.ekspert, update.ekspert),
    behovForBistand,
    nav: mergeShallow(b.nav, update.nav),
  };
};

const SKJEMA_CACHE_NAME = "mock-skjema-v1-store";
const SKJEMA_CACHE_URL = "/mock/skjema/store";

const loadSkjemaStore = async () => {
  if (typeof caches === "undefined") return;
  try {
    const cache = await caches.open(SKJEMA_CACHE_NAME);
    const cached = await cache.match(SKJEMA_CACHE_URL);
    if (!cached) return;
    const payload = (await cached.json()) as MockSkjema[];
    skjemaStore.clear();
    for (const entry of payload) {
      skjemaStore.set(entry.id, entry);
    }
  } catch {
    // Ignore cache errors; fall back to in-memory store.
  }
};

const persistSkjemaStore = async () => {
  if (typeof caches === "undefined") return;
  try {
    const cache = await caches.open(SKJEMA_CACHE_NAME);
    await cache.put(
      SKJEMA_CACHE_URL,
      new Response(JSON.stringify(Array.from(skjemaStore.values())), {
        headers: { "Content-Type": "application/json" },
      })
    );
  } catch {
    // Ignore persistence errors.
  }
};

let skjemaStoreLoaded = false;
const ensureSkjemaStoreLoaded = async () => {
  if (skjemaStoreLoaded) return;
  await loadSkjemaStore();
  if (skjemaStore.size === 0) {
    const inputs = createEmptyInputs();
    inputs.virksomhet.virksomhetsnummer = "123456789";
    inputs.virksomhet.virksomhetsnavn = "Eksempel Bedrift AS";
    inputs.virksomhet.beliggenhetsadresse = "Testveien 1, 0557 Oslo";
    inputs.virksomhet.kontaktperson.navn = "Lise Kontakt";
    inputs.virksomhet.kontaktperson.epost = "lise.kontakt@eksempel.no";
    inputs.virksomhet.kontaktperson.telefonnummer = "99112233";
    inputs.ansatt.fnr = MOCK_BRUKER;
    inputs.ansatt.navn = "Ola Nordmann";
    inputs.ekspert.navn = "Dr. Ekspert";
    inputs.ekspert.virksomhet = "Ekspert & Co";
    inputs.ekspert.godkjentUtdanningEllerAutorisasjon = ["Psykolog"];
    inputs.ekspert.relevantKompetanse = [
      "Arbeidsplassvurdering",
      "Tilrettelegging på arbeidsplassen",
    ];
    inputs.behovForBistand.begrunnelse = "Behov for tilrettelegging etter skade.";
    inputs.behovForBistand.behov = "Ressurs til tilrettelegging og oppfolging.";
    inputs.behovForBistand.timer = "80";
    inputs.behovForBistand.estimertKostnad = "150000";
    inputs.behovForBistand.tilrettelegging = "Tilrettelegging av arbeidsoppgaver.";
    inputs.behovForBistand.startdato = "2024-09-01";
    inputs.nav.kontaktperson = "Nav Kontakt";

    const now = nowIso();
    const entry: MockSkjema = {
      id: randomId(),
      status: "innsendt",
      data: inputs,
      opprettetAv: MOCK_BRUKER,
      opprettetTidspunkt: now,
      innsendtTidspunkt: now,
      beslutning: {
        status: "godkjent",
        tidspunkt: now,
      },
    };
    skjemaStore.set(entry.id, entry);

    const utenKontonummerInputs = createEmptyInputs();
    utenKontonummerInputs.virksomhet.virksomhetsnummer = "444555666";
    utenKontonummerInputs.virksomhet.virksomhetsnavn = "Mangler Konto AS";
    utenKontonummerInputs.virksomhet.beliggenhetsadresse = "Mockveien 4, 2317 Hamar";
    utenKontonummerInputs.virksomhet.kontaktperson.navn = "Kari Kontakt";
    utenKontonummerInputs.virksomhet.kontaktperson.epost = "kari.kontakt@manglerkonto.no";
    utenKontonummerInputs.virksomhet.kontaktperson.telefonnummer = "99001122";
    utenKontonummerInputs.ansatt.fnr = MOCK_BRUKER;
    utenKontonummerInputs.ansatt.navn = "Per Persen";
    utenKontonummerInputs.ekspert.navn = "Dr. Hjelpsom";
    utenKontonummerInputs.ekspert.virksomhet = "Ekspert & Co";
    utenKontonummerInputs.ekspert.godkjentUtdanningEllerAutorisasjon = ["Fysioterapeut"];
    utenKontonummerInputs.ekspert.relevantKompetanse = [
      "Arbeidsplassvurdering",
      "Tilrettelegging på arbeidsplassen",
    ];
    utenKontonummerInputs.behovForBistand.begrunnelse = "Behov for tilrettelegging etter skade.";
    utenKontonummerInputs.behovForBistand.behov = "Ressurs til tilrettelegging og oppfolging.";
    utenKontonummerInputs.behovForBistand.timer = "60";
    utenKontonummerInputs.behovForBistand.estimertKostnad = "120000";
    utenKontonummerInputs.behovForBistand.tilrettelegging = "Tilrettelegging av arbeidsoppgaver.";
    utenKontonummerInputs.behovForBistand.startdato = "2024-11-01";
    utenKontonummerInputs.nav.kontaktperson = "Nav Kontakt";

    const utenKontonummerEntry: MockSkjema = {
      id: randomId(),
      status: "innsendt",
      data: utenKontonummerInputs,
      opprettetAv: MOCK_BRUKER,
      opprettetTidspunkt: now,
      innsendtTidspunkt: now,
      beslutning: {
        status: "godkjent",
        tidspunkt: now,
      },
    };
    skjemaStore.set(utenKontonummerEntry.id, utenKontonummerEntry);

    const rejectedInputs = createEmptyInputs();
    rejectedInputs.virksomhet.virksomhetsnummer = "987654321";
    rejectedInputs.virksomhet.virksomhetsnavn = "Testfirma Norge AS";
    rejectedInputs.virksomhet.beliggenhetsadresse = "Eksempelveien 2, 7010 Trondheim";
    rejectedInputs.virksomhet.kontaktperson.navn = "Morten Kontakt";
    rejectedInputs.virksomhet.kontaktperson.epost = "morten.kontakt@testfirma.no";
    rejectedInputs.virksomhet.kontaktperson.telefonnummer = "99887766";
    rejectedInputs.ansatt.fnr = "02030454321";
    rejectedInputs.ansatt.navn = "Eva Hansen";
    rejectedInputs.ekspert.navn = "Anne Ekspert";
    rejectedInputs.ekspert.virksomhet = "Ekspert Partner";
    rejectedInputs.ekspert.godkjentUtdanningEllerAutorisasjon = ["Ergoterapeut"];
    rejectedInputs.ekspert.relevantKompetanse = [
      "Tilrettelegging på arbeidsplassen",
      "Arbeidsplassvurdering",
    ];
    rejectedInputs.behovForBistand.begrunnelse = "Uklart behov for bistand.";
    rejectedInputs.behovForBistand.behov = "Avklaring av mulige tiltak.";
    rejectedInputs.behovForBistand.timer = "40";
    rejectedInputs.behovForBistand.estimertKostnad = "60000";
    rejectedInputs.behovForBistand.tilrettelegging = "Vurdering av alternative oppgaver.";
    rejectedInputs.behovForBistand.startdato = "2024-10-15";
    rejectedInputs.nav.kontaktperson = "Nav Veileder";

    const rejectedEntry: MockSkjema = {
      id: randomId(),
      status: "innsendt",
      data: rejectedInputs,
      opprettetAv: MOCK_BRUKER,
      opprettetTidspunkt: now,
      innsendtTidspunkt: now,
      beslutning: {
        status: "avlyst",
        tidspunkt: now,
      },
    };
    skjemaStore.set(rejectedEntry.id, rejectedEntry);

    const avslattInputs = deepCopy(rejectedInputs);
    avslattInputs.ansatt.fnr = "03040565432";
    avslattInputs.ansatt.navn = "Ola Avslag";
    const avslattEntry: MockSkjema = {
      id: randomId(),
      status: "innsendt",
      data: avslattInputs,
      opprettetAv: MOCK_BRUKER,
      opprettetTidspunkt: now,
      innsendtTidspunkt: now,
      beslutning: {
        status: "avslatt",
        tidspunkt: now,
      },
    };
    skjemaStore.set(avslattEntry.id, avslattEntry);
    await persistSkjemaStore();
  }
  if (leggTilVedtakssoknader()) {
    await persistSkjemaStore();
  }
  skjemaStoreLoaded = true;
};

type MockVedtaksbrev = {
  utfall: "INNVILGET" | "INNVILGET_REDUSERT" | "AVSLATT";
  vedtaksdato: string;
  innvilgetBelop: string | null;
  soknadssum: string | null;
  tiltaksperiode: { fra: string; til: string } | null;
  refusjonsfrist: string | null;
  deltakerNavn: string;
  virksomhetsnavn: string;
};

export const MOCK_VEDTAK_SOKNAD_ID = {
  INNVILGET: "7e0d5a00-0000-4000-8000-000000000691",
  INNVILGET_REDUSERT: "7e0d5a00-0000-4000-8000-000000000692",
  AVSLATT: "7e0d5a00-0000-4000-8000-000000000693",
} as const;

const mockVedtaksbrev: Record<string, MockVedtaksbrev> = {
  [MOCK_VEDTAK_SOKNAD_ID.INNVILGET]: {
    utfall: "INNVILGET",
    vedtaksdato: "15. oktober 2026",
    innvilgetBelop: "50 000",
    soknadssum: "50 000",
    tiltaksperiode: { fra: "1. november 2026", til: "31. januar 2027" },
    refusjonsfrist: "31. juli 2027",
    deltakerNavn: "Kari Innvilget",
    virksomhetsnavn: "Eksempel Bedrift AS",
  },
  [MOCK_VEDTAK_SOKNAD_ID.INNVILGET_REDUSERT]: {
    utfall: "INNVILGET_REDUSERT",
    vedtaksdato: "15. oktober 2026",
    innvilgetBelop: "40 000",
    soknadssum: "50 000",
    tiltaksperiode: { fra: "1. november 2026", til: "31. januar 2027" },
    refusjonsfrist: "31. juli 2027",
    deltakerNavn: "Per Redusert",
    virksomhetsnavn: "Eksempel Bedrift AS",
  },
  [MOCK_VEDTAK_SOKNAD_ID.AVSLATT]: {
    utfall: "AVSLATT",
    vedtaksdato: "15. oktober 2026",
    innvilgetBelop: null,
    soknadssum: "50 000",
    tiltaksperiode: null,
    refusjonsfrist: null,
    deltakerNavn: "Ola Avslått",
    virksomhetsnavn: "Eksempel Bedrift AS",
  },
};

export const MOCK_AVSLUTTET_SOKNAD_ID = {
  SOKNAD_TRUKKET: "7e0d5a00-0000-4000-8000-000000000694",
  SOKNAD_AVVIST: "7e0d5a00-0000-4000-8000-000000000695",
} as const;

type MockAvsluttetSoknad = {
  arsak: "SOKNAD_TRUKKET" | "SOKNAD_AVVIST";
  dato: string;
  deltakerNavn: string;
  virksomhetsnavn: string;
  soknadssum: string | null;
};

const mockAvsluttetSoknad: Record<string, MockAvsluttetSoknad> = {
  [MOCK_AVSLUTTET_SOKNAD_ID.SOKNAD_TRUKKET]: {
    arsak: "SOKNAD_TRUKKET",
    dato: "20. oktober 2026",
    deltakerNavn: "Tora Trukket",
    virksomhetsnavn: "Eksempel Bedrift AS",
    soknadssum: "50 000",
  },
  [MOCK_AVSLUTTET_SOKNAD_ID.SOKNAD_AVVIST]: {
    arsak: "SOKNAD_AVVIST",
    dato: "21. oktober 2026",
    deltakerNavn: "Aksel Avvist",
    virksomhetsnavn: "Eksempel Bedrift AS",
    soknadssum: "50 000",
  },
};

type MockBeslutning = { deltakerNavn: string; virksomhetsnavn: string; status: string };

const mockBeslutninger = (): Array<[string, MockBeslutning]> => [
  ...Object.entries(mockVedtaksbrev).map(([id, vedtak]): [string, MockBeslutning] => [
    id,
    { ...vedtak, status: vedtak.utfall === "AVSLATT" ? "avslatt" : "godkjent" },
  ]),
  ...Object.entries(mockAvsluttetSoknad).map(([id, avsluttet]): [string, MockBeslutning] => [
    id,
    { ...avsluttet, status: avsluttet.arsak === "SOKNAD_TRUKKET" ? "trukket" : "avvist" },
  ]),
];

// Faste id-er og eldre tidspunkt, så søknadene med vedtak, og de trukne og avviste, kan åpnes
// direkte og havner etter de andre søknadene i oversikten. Legges til også når cachen allerede har
// søknader.
const leggTilVedtakssoknader = () => {
  let lagtTil = false;
  for (const [id, vedtak] of mockBeslutninger()) {
    if (skjemaStore.has(id)) continue;
    const inputs = createEmptyInputs();
    inputs.virksomhet.virksomhetsnummer = "123456789";
    inputs.virksomhet.virksomhetsnavn = vedtak.virksomhetsnavn;
    inputs.virksomhet.beliggenhetsadresse = "Testveien 1, 0557 Oslo";
    inputs.virksomhet.kontaktperson.navn = "Lise Kontakt";
    inputs.virksomhet.kontaktperson.epost = "lise.kontakt@eksempel.no";
    inputs.virksomhet.kontaktperson.telefonnummer = "99112233";
    inputs.ansatt.fnr = MOCK_BRUKER;
    inputs.ansatt.navn = vedtak.deltakerNavn;
    inputs.ekspert.navn = "Eva Ekspert";
    inputs.ekspert.virksomhet = "Ekspert & Co";
    inputs.ekspert.godkjentUtdanningEllerAutorisasjon = ["Psykolog"];
    inputs.ekspert.relevantKompetanse = ["Arbeidsplassvurdering"];
    inputs.behovForBistand.begrunnelse = "Behov for tilrettelegging etter skade.";
    inputs.behovForBistand.behov = "Kartlegging og råd om tilrettelegging.";
    inputs.behovForBistand.timer = "40";
    inputs.behovForBistand.estimertKostnad = "50000";
    inputs.behovForBistand.tilrettelegging = "Tilrettelegging av arbeidsoppgaver.";
    inputs.behovForBistand.startdato = "2026-11-01";
    inputs.nav.kontaktperson = "Nav Kontakt";

    const tidspunkt = "2026-10-01T10:00:00.000Z";
    skjemaStore.set(id, {
      id,
      status: "innsendt",
      data: inputs,
      opprettetAv: MOCK_BRUKER,
      opprettetTidspunkt: tidspunkt,
      innsendtTidspunkt: tidspunkt,
      beslutning: {
        status: vedtak.status,
        tidspunkt: "2026-10-15T10:00:00.000Z",
      },
    });
    lagtTil = true;
  }
  return lagtTil;
};

const toNumericString = (value: SoknadInputs["behovForBistand"]["timer"]): string => {
  if (typeof value === "string") return value.trim();
  if (typeof value === "number" && Number.isFinite(value)) return String(value);
  return "";
};

const toStartdatoString = (value: SoknadInputs["behovForBistand"]["startdato"]): string =>
  ensureIsoDateString(typeof value === "string" ? value : null);

const toUtkastDto = (entry: MockSkjema) => {
  const data = entry.data ?? createEmptyInputs();
  return {
    id: entry.id,
    status: "utkast" as const,
    virksomhet: deepCopy(data.virksomhet),
    ansatt: deepCopy(data.ansatt),
    ekspert: deepCopy(data.ekspert),
    behovForBistand: {
      ...deepCopy(data.behovForBistand),
      timer: toNumericString(data.behovForBistand.timer),
      estimertKostnad: toNumericString(data.behovForBistand.estimertKostnad),
      startdato: toStartdatoString(data.behovForBistand.startdato),
    },
    nav: deepCopy(data.nav),
    opprettetAv: entry.opprettetAv,
    opprettetTidspunkt: entry.opprettetTidspunkt,
    deltakerBekreftet: entry.deltakerBekreftet ?? false,
  };
};

const toSkjemaDto = (entry: MockSkjema) => {
  const data = entry.data ?? createEmptyInputs();
  return {
    id: entry.id,
    status: "innsendt" as const,
    virksomhet: deepCopy(data.virksomhet),
    ansatt: deepCopy(data.ansatt),
    ekspert: deepCopy(data.ekspert),
    behovForBistand: {
      ...deepCopy(data.behovForBistand),
      timer: toNumericString(data.behovForBistand.timer),
      estimertKostnad: toNumericString(data.behovForBistand.estimertKostnad),
      startdato: toStartdatoString(data.behovForBistand.startdato),
    },
    nav: deepCopy(data.nav),
    opprettetAv: entry.opprettetAv,
    opprettetTidspunkt: entry.opprettetTidspunkt,
    innsendtTidspunkt: entry.innsendtTidspunkt,
    beslutning: entry.beslutning,
  };
};

const getSkjemaStatusParam = (request: Request): SkjemaStatus | null => {
  const url = new URL(request.url);
  const status = (url.searchParams.get("status") ?? "innsendt").toLowerCase();
  if (status === "utkast" || status === "innsendt") {
    return status;
  }
  return null;
};

const getParamValue = (value: string | readonly string[] | undefined): string | null => {
  if (!value) return null;
  return typeof value === "string" ? value : (value[0] ?? null);
};

const isStrictIsoDate = (value: unknown): value is string => {
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00.000Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === value;
};

const mockUgyldigInput = (felt: string, message: string) =>
  HttpResponse.json({ kode: "UGYLDIG_INPUT", felt, message }, { status: 400 });

const MOCK_DELTAKER_NAVN = "Mona Moonlight";

// Disse fødselsnumrene gir feilsvar fra POST og valider-deltaker, så feilvisningene kan testes i mocken.
const MOCK_VALIDER_DELTAKER_FEIL: Record<string, { status: number; message: string }> = {
  "01819030037": { status: 422, message: "Fant ikke aktivt arbeidsforhold i virksomheten." },
  "01819030118": { status: 429, message: "For mange oppslag." },
  "01819030207": { status: 503, message: "Oppslaget feilet." },
};

const finnOrganisasjonsnavn = (orgnr: string, liste = organisasjoner): string | null => {
  for (const org of liste) {
    if (org.orgnr === orgnr) return org.navn;
    const treff = finnOrganisasjonsnavn(orgnr, org.underenheter);
    if (treff) return treff;
  }
  return null;
};

type ValiderDeltakerBody = { fnr?: string; virksomhetsnummer?: string };

const mockValiderDeltakerFeil = (fnr: string | undefined): Response | null => {
  const feil = MOCK_VALIDER_DELTAKER_FEIL[fnr ?? ""];
  return feil ? HttpResponse.json({ message: feil.message }, { status: feil.status }) : null;
};

const medDeltaker = (data: SoknadInputs, deltaker: ValiderDeltakerBody): SoknadInputs => {
  const virksomhetsnummer = deltaker.virksomhetsnummer ?? "";
  return {
    ...data,
    ansatt: { fnr: deltaker.fnr ?? "", navn: MOCK_DELTAKER_NAVN },
    virksomhet: {
      ...data.virksomhet,
      virksomhetsnummer,
      virksomhetsnavn: finnOrganisasjonsnavn(virksomhetsnummer) ?? "",
    },
  };
};

// Som i backend: bare orgnr leses fra klienten, og navnet slås opp i Enhetsregisteret når orgnr er endret.
const medEkspertVirksomhet = (
  payload: Partial<SoknadInputs>,
  lagretOrgnr: string | null | undefined
): Partial<SoknadInputs> | Response => {
  if (!payload.ekspert) return payload;
  const ekspert: Partial<SoknadInputs["ekspert"]> = { ...payload.ekspert };
  const orgnr = ekspert.virksomhetOrgnr?.trim() || null;
  if (!orgnr) {
    Object.assign(ekspert, { virksomhet: "", virksomhetNavn: null, virksomhetOrgnr: null });
  } else if (orgnr === lagretOrgnr) {
    delete ekspert.virksomhet;
    delete ekspert.virksomhetNavn;
    delete ekspert.virksomhetOrgnr;
  } else {
    if (!/^\d{9}$/.test(orgnr))
      return mockUgyldigInput("ekspert.virksomhetOrgnr", "må være 9 siffer");
    if (orgnr === MOCK_EREG_FEIL_ORGNR) {
      return HttpResponse.json(
        {
          kode: "OPPSLAG_FEILET",
          message: "oppslag av virksomhet i Enhetsregisteret feilet, prøv igjen senere",
        },
        { status: 503 }
      );
    }
    const treff = eregOrganisasjoner.find((org) => org.organisasjonsnummer === orgnr);
    if (!treff)
      return mockUgyldigInput("ekspert.virksomhetOrgnr", "finnes ikke i Enhetsregisteret");
    Object.assign(ekspert, {
      virksomhet: `${treff.navn} (${orgnr})`,
      virksomhetNavn: treff.navn,
      virksomhetOrgnr: orgnr,
    });
  }
  return { ...payload, ekspert: ekspert as SoknadInputs["ekspert"] };
};

// Som i backend: deltaker og virksomhet settes bare av valider-deltaker.
const utenDeltakerOgVirksomhet = (payload: Partial<SoknadInputs>): Partial<SoknadInputs> => {
  const rest: Partial<SoknadInputs> = { ...payload };
  delete rest.ansatt;
  if (payload.virksomhet) {
    const virksomhet = { ...payload.virksomhet } as Partial<SoknadInputs["virksomhet"]>;
    delete virksomhet.virksomhetsnummer;
    delete virksomhet.virksomhetsnavn;
    rest.virksomhet = virksomhet as SoknadInputs["virksomhet"];
  }
  return rest;
};

const ugyldigInput = (verdi: unknown, sti = ""): Response | null => {
  if (typeof verdi === "string") {
    if (!/[<>]/.test(verdi)) return null;
    return HttpResponse.json(
      {
        kode: "UGYLDIG_INPUT",
        message: `Ugyldig verdi i felt '${sti}': inneholder < eller >`,
        felt: sti,
      },
      { status: 400 }
    );
  }
  if (Array.isArray(verdi)) {
    for (const [index, element] of verdi.entries()) {
      const feil = ugyldigInput(element, `${sti}[${index}]`);
      if (feil) return feil;
    }
  } else if (verdi && typeof verdi === "object") {
    for (const [nøkkel, barn] of Object.entries(verdi)) {
      const feil = ugyldigInput(barn, sti ? `${sti}.${nøkkel}` : nøkkel);
      if (feil) return feil;
    }
  }
  return null;
};

const loginSessionJson = {
  session: {
    ends_in_seconds: 3600,
  },
  tokens: {
    expire_in_seconds: 3600,
  },
};

// Én blank A4-side, så pdf.js kan vise forhåndsvisningen.
const mockPdfBytes = (): Uint8Array => {
  const objekter = [
    "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
    "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
    "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << >> >>\nendobj\n",
  ];
  let pdf = "%PDF-1.4\n";
  const offsetter = [0];
  for (const objekt of objekter) {
    offsetter.push(pdf.length);
    pdf += objekt;
  }
  const xrefStart = pdf.length;
  pdf += `xref\n0 ${offsetter.length}\n0000000000 65535 f \n`;
  pdf += offsetter
    .slice(1)
    .map((offset) => `${String(offset).padStart(10, "0")} 00000 n \n`)
    .join("");
  pdf += `trailer\n<< /Size ${offsetter.length} /Root 1 0 R >>\nstartxref\n${xrefStart}\n%%EOF\n`;
  return new TextEncoder().encode(pdf);
};

const createMockTilskuddsbrevHtml = () => [
  {
    tilsagnNummer: "2024-123-1",
    html: `
      <div>
        <p>NAV og dere har blitt enige om dette:</p>
        <p>Tiltaket: Ekspertbistand</p>
        <p>Deltakeren: Ola Nordmann</p>
        <p>Utbetalingsperioden: 2024-09-01 - 2024-12-31</p>
        <p>Støtten fra NAV: 150000 kroner</p>
      </div>
    `,
  },
  {
    tilsagnNummer: "2024-123-2",
    html: `
      <div>
        <p>NAV og dere har blitt enige om dette:</p>
        <p>Tiltaket: Ekspertbistand</p>
        <p>Deltakeren: Eva Hansen</p>
        <p>Utbetalingsperioden: 2025-01-01 - 2025-03-31</p>
        <p>Støtten fra NAV: 90000 kroner</p>
      </div>
    `,
  },
];

export const handlers = [
  http.get("/internal/isAlive", () => HttpResponse.json({ status: "ok" })),
  http.get(EKSPERTBISTAND_ORGANISASJONER_PATH, () =>
    HttpResponse.json({ hierarki: organisasjoner })
  ),
  http.get(EKSPERTBISTAND_EREG_ORGANISASJON_PATH(":orgnr"), ({ params }) => {
    const orgnr = getParamValue(params.orgnr);
    if (!orgnr || !/^\d{9}$/.test(orgnr)) {
      return HttpResponse.json({ message: "ugyldig orgnr" }, { status: 400 });
    }

    const treff = eregOrganisasjoner.filter((org) => org.organisasjonsnummer == orgnr);
    return HttpResponse.json(treff);
  }),
  http.get(EKSPERTBISTAND_EREG_ORGANISASJONER_PATH, ({ request }) => {
    const navn = new URL(request.url).searchParams.get("navn")?.trim() ?? "";
    if (navn.length < 2) {
      return HttpResponse.json({ message: "søkeord må være minst 2 tegn" }, { status: 400 });
    }
    const treff = eregOrganisasjoner.filter((org) =>
      org.navn.toLowerCase().includes(navn.toLowerCase())
    );
    return HttpResponse.json(treff);
  }),
  http.get(`${EKSPERTBISTAND_EREG_ADRESSE_PATH}/:orgnr/adresse`, ({ params }) => {
    const orgnr = getParamValue(params.orgnr);
    if (!orgnr || !/^\d{9}$/.test(orgnr)) {
      return HttpResponse.json({ message: "ugyldig orgnr" }, { status: 400 });
    }
    const adresse = eregAdresser[orgnr];
    if (!adresse) {
      return HttpResponse.json({ message: "adresse ikke funnet" }, { status: 404 });
    }
    return HttpResponse.json({ adresse });
  }),
  http.get(`${EKSPERTBISTAND_KONTONUMMER_PATH}/:orgnr`, ({ params }) => {
    const orgnr = getParamValue(params.orgnr);
    if (!orgnr || !/^\d{9}$/.test(orgnr)) {
      return HttpResponse.json({ message: "ugyldig orgnr" }, { status: 400 });
    }
    return HttpResponse.json({ finnes: orgnr in kontonumre });
  }),
  http.get("/api/soknad/draft", async () => {
    const currentDraft = await loadDraft();
    return HttpResponse.json(currentDraft);
  }),
  http.post("/api/soknad/draft", async ({ request }) => {
    try {
      const payload = (await request.json()) as SoknadInputs;
      await persistDraftLocal(payload);
    } catch {
      await persistDraftLocal(null);
    }
    return HttpResponse.json({ status: "stored" });
  }),
  http.delete("/api/soknad/draft", async () => {
    await persistDraftLocal(null);
    return HttpResponse.json({ status: "deleted" });
  }),
  http.post(EKSPERTBISTAND_API_PATH, async ({ request }) => {
    await ensureSkjemaStoreLoaded();
    const deltaker = (await request.json().catch(() => null)) as ValiderDeltakerBody | null;
    if (!deltaker) {
      return HttpResponse.json({ message: "mangler deltaker" }, { status: 400 });
    }
    const mockFeil = mockValiderDeltakerFeil(deltaker.fnr);
    if (mockFeil) return mockFeil;
    const id = randomId();
    const now = nowIso();
    const entry: MockSkjema = {
      id,
      status: "utkast",
      data: medDeltaker(createEmptyInputs(), deltaker),
      deltakerBekreftet: true,
      opprettetAv: MOCK_BRUKER,
      opprettetTidspunkt: now,
    };
    skjemaStore.set(id, entry);
    await persistSkjemaStore();
    return HttpResponse.json(toUtkastDto(entry), { status: 201 });
  }),
  http.post(`${EKSPERTBISTAND_API_PATH}/:id/sluttrapport`, async ({ params, request }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    if (!skjemaStore.has(id)) {
      return HttpResponse.json({ message: "søknad ikke funnet" }, { status: 404 });
    }

    const formData = await request.formData();
    const filer = formData.getAll("filer").filter((f): f is File => f instanceof File);

    if (filer.length === 0) {
      return HttpResponse.json({ message: "Minst én fil må lastes opp" }, { status: 400 });
    }
    if (filer.length > MOCK_MAKS_ANTALL_VEDLEGG) {
      return HttpResponse.json(
        { message: `Maks ${MOCK_MAKS_ANTALL_VEDLEGG} filer tillatt` },
        { status: 400 }
      );
    }
    for (const fil of filer) {
      if (fil.size > MOCK_MAKS_VEDLEGG_STORRELSE_BYTES) {
        return HttpResponse.json(
          { message: `Filen '${fil.name}' overskrider maks 10 MB` },
          { status: 413 }
        );
      }
    }

    sluttrapportStore.set(id, {
      filnavn: filer[0]?.name ?? "vedlegg.pdf",
      opprettet: new Date().toISOString(),
      storrelse: filer[0]?.size ?? 0,
      status: "MOTTATT",
      vurdertTidspunkt: null,
      begrunnelse: null,
    });

    return new HttpResponse(null, { status: 201 });
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id/sluttrapport`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    if (!skjemaStore.has(id)) {
      return HttpResponse.json({ message: "søknad ikke funnet" }, { status: 404 });
    }
    const status = sluttrapportStore.get(id);
    if (!status) {
      return new HttpResponse(null, { status: 204 });
    }
    return HttpResponse.json(status, { status: 200 });
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id/refusjon/maksbelop`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    if (!skjemaStore.has(id)) {
      return HttpResponse.json({ message: "søknad ikke funnet" }, { status: 404 });
    }
    return HttpResponse.json({ maksBelopKroner: MOCK_REFUSJON_MAKS_BELOP }, { status: 200 });
  }),
  http.post(`${EKSPERTBISTAND_API_PATH}/:id/refusjon`, async ({ params, request }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    if (!skjemaStore.has(id)) {
      return HttpResponse.json({ message: "søknad ikke funnet" }, { status: 404 });
    }
    const eksisterende = refusjonStore.get(id);
    if (eksisterende && eksisterende.status !== "NY_INNSENDING_KREVES") {
      return HttpResponse.json(
        { message: "Refusjonskrav er allerede sendt inn for denne saken" },
        { status: 409 }
      );
    }

    const formData = await request.formData();
    const belop = formData.get("belop");
    const filer = formData.getAll("filer").filter((f): f is File => f instanceof File);

    if (typeof belop !== "string" || !/^\d+$/.test(belop)) {
      return HttpResponse.json({ message: "Ugyldig beløp" }, { status: 400 });
    }
    if (Number(belop) > MOCK_REFUSJON_MAKS_BELOP) {
      return HttpResponse.json(
        {
          message: `Beløpet kan ikke være høyere enn innvilget beløp (${MOCK_REFUSJON_MAKS_BELOP.toLocaleString("nb-NO")} kr)`,
        },
        { status: 400 }
      );
    }
    if (filer.length === 0) {
      return HttpResponse.json({ message: "Minst én fil må lastes opp" }, { status: 400 });
    }
    if (filer.length > MOCK_MAKS_ANTALL_VEDLEGG) {
      return HttpResponse.json(
        { message: `Maks ${MOCK_MAKS_ANTALL_VEDLEGG} filer tillatt` },
        { status: 400 }
      );
    }
    for (const fil of filer) {
      if (fil.size > MOCK_MAKS_VEDLEGG_STORRELSE_BYTES) {
        return HttpResponse.json(
          { message: `Filen '${fil.name}' overskrider maks 10 MB` },
          { status: 413 }
        );
      }
    }
    const vedlegg = await Promise.all(
      filer.map(async (f) => ({
        id: crypto.randomUUID(),
        filnavn: f.name,
        storrelse: f.size,
        innhold: new Uint8Array(await f.arrayBuffer()),
      }))
    );
    if (refusjonStore.get(id) !== eksisterende) {
      return HttpResponse.json(
        { message: "Refusjonskrav er allerede sendt inn for denne saken" },
        { status: 409 }
      );
    }
    refusjonStore.set(id, {
      refusjonskravId: randomId(),
      status: "MOTTATT",
      vurdertTidspunkt: null,
      begrunnelse: null,
      belopKroner: Number(belop),
      opprettet: new Date().toISOString(),
      kontonummer: null,
      vedlegg,
    });

    return new HttpResponse(null, { status: 201 });
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id/refusjon`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    if (!skjemaStore.has(id)) {
      return HttpResponse.json({ message: "søknad ikke funnet" }, { status: 404 });
    }
    const status = refusjonStore.get(id);
    if (!status) {
      return new HttpResponse(null, { status: 204 });
    }
    return HttpResponse.json(
      {
        refusjonskravId: status.refusjonskravId,
        belopKroner: status.belopKroner,
        status: status.status,
        vurdertTidspunkt: status.vurdertTidspunkt,
        begrunnelse: status.status === "NY_INNSENDING_KREVES" ? status.begrunnelse : null,
        opprettet: status.opprettet,
        kontonummer: status.kontonummer,
        vedlegg: status.vedlegg.map((v) => ({
          id: v.id,
          filnavn: v.filnavn,
          storrelse: v.storrelse,
        })),
      },
      { status: 200 }
    );
  }),
  http.get(
    `${EKSPERTBISTAND_API_PATH}/:id/refusjon/:refusjonskravId/forhandsvarsel`,
    async ({ params }) => {
      await ensureSkjemaStoreLoaded();
      const id = getParamValue(params.id);
      const refusjonskravId = getParamValue(params.refusjonskravId);
      if (!id || !refusjonskravId) {
        return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
      }
      if (!skjemaStore.has(id)) {
        return HttpResponse.json({ message: "søknad ikke funnet" }, { status: 404 });
      }
      const status = refusjonStore.get(id);
      if (!status || status.refusjonskravId !== refusjonskravId) {
        return HttpResponse.json({ message: "forhåndsvarsel ikke funnet" }, { status: 404 });
      }
      return HttpResponse.json(
        {
          id: null,
          status: "IKKE_SENDT",
          begrunnelseArbeidsgiver: null,
          sendtTidspunkt: null,
          svarfrist: null,
          journalfoert: false,
          varslet: false,
          kanSvare: false,
          stengtArsak: null,
          svar: null,
        },
        { status: 200 }
      );
    }
  ),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id/refusjon/vedlegg/:vedleggId`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    const vedleggId = getParamValue(params.vedleggId);
    if (!id || !vedleggId) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    if (!skjemaStore.has(id)) {
      return HttpResponse.json({ message: "søknad ikke funnet" }, { status: 404 });
    }
    const vedlegg = refusjonStore.get(id)?.vedlegg.find((v) => v.id === vedleggId);
    if (!vedlegg) {
      return HttpResponse.json({ message: "vedlegg ikke funnet" }, { status: 404 });
    }
    return new HttpResponse(vedlegg.innhold, {
      status: 200,
      headers: {
        "Content-Type": "application/pdf",
        "Content-Disposition": `attachment; filename="${vedlegg.filnavn}"`,
      },
    });
  }),
  http.get(EKSPERTBISTAND_API_PATH, async ({ request }) => {
    await ensureSkjemaStoreLoaded();
    const status = getSkjemaStatusParam(request);
    if (!status) {
      return HttpResponse.json(
        { message: "ugyldig parameter status, gyldige verdier er: utkast, innsendt" },
        { status: 400 }
      );
    }
    const results = Array.from(skjemaStore.values())
      .filter((entry) => entry.status === status)
      .sort((a, b) => b.opprettetTidspunkt.localeCompare(a.opprettetTidspunkt))
      .map((entry) => (entry.status === "utkast" ? toUtkastDto(entry) : toSkjemaDto(entry)));
    return HttpResponse.json(results);
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/maks-sats`, ({ request }) => {
    const startdato = new URL(request.url).searchParams.get("startdato");
    if (!isStrictIsoDate(startdato) || startdato < MOCK_MAKS_SATS_GYLDIG_FRA) {
      return mockUgyldigInput(
        "startdato",
        "Startdato må være en gyldig dato fra og med 2026-01-01."
      );
    }
    return HttpResponse.json({
      gyldigFra: MOCK_MAKS_SATS_GYLDIG_FRA,
      belop: MOCK_MAKS_SATS_BELOP,
    });
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id/vedtak`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const vedtak = mockVedtaksbrev[getParamValue(params.id) ?? ""];
    if (!vedtak) {
      return HttpResponse.json({ message: "vedtak ikke funnet" }, { status: 404 });
    }
    return HttpResponse.json(vedtak);
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id/vedtak/brev-pdf`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    if (!mockVedtaksbrev[getParamValue(params.id) ?? ""]) {
      return HttpResponse.json({ message: "vedtak ikke funnet" }, { status: 404 });
    }
    return new HttpResponse(mockPdfBytes(), {
      headers: {
        "Content-Type": "application/pdf",
        "Content-Disposition": 'attachment; filename="Vedtaksbrev ekspertbistand.pdf"',
      },
    });
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id/avslutt-uten-vedtak`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const avsluttet = mockAvsluttetSoknad[getParamValue(params.id) ?? ""];
    if (!avsluttet) {
      return HttpResponse.json({ message: "avslutning uten vedtak ikke funnet" }, { status: 404 });
    }
    return HttpResponse.json(avsluttet);
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id/avslutt-uten-vedtak/brev-pdf`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const avsluttet = mockAvsluttetSoknad[getParamValue(params.id) ?? ""];
    if (!avsluttet) {
      return HttpResponse.json({ message: "avslutning uten vedtak ikke funnet" }, { status: 404 });
    }
    const filnavn =
      avsluttet.arsak === "SOKNAD_TRUKKET"
        ? "soknad-trukket-arbeidsgiver.pdf"
        : "soknad-avvist-arbeidsgiver.pdf";
    return new HttpResponse(mockPdfBytes(), {
      headers: {
        "Content-Type": "application/pdf",
        "Content-Disposition": `attachment; filename="${filnavn}"`,
      },
    });
  }),
  http.get(`${EKSPERTBISTAND_API_PATH}/:id`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    const entry = skjemaStore.get(id);
    if (!entry) {
      return HttpResponse.json({ message: "skjema ikke funnet" }, { status: 404 });
    }
    return HttpResponse.json(entry.status === "utkast" ? toUtkastDto(entry) : toSkjemaDto(entry));
  }),
  http.patch(`${EKSPERTBISTAND_API_PATH}/:id`, async ({ params, request }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    const entry = skjemaStore.get(id);
    if (!entry || entry.status !== "utkast") {
      return HttpResponse.json({ message: "skjema ikke i utkast-status" }, { status: 409 });
    }
    let payload: Partial<SoknadInputs>;
    try {
      payload = (await request.json()) as Partial<SoknadInputs>;
    } catch {
      return HttpResponse.json({ message: "ugyldig payload" }, { status: 400 });
    }
    const ugyldig = ugyldigInput(payload);
    if (ugyldig) return ugyldig;
    const medEkspert = medEkspertVirksomhet(payload, entry.data?.ekspert?.virksomhetOrgnr);
    if (medEkspert instanceof Response) return medEkspert;
    entry.data = mergeInputs(
      entry.data as Partial<SoknadInputs>,
      utenDeltakerOgVirksomhet(medEkspert)
    );
    skjemaStore.set(id, entry);
    await persistSkjemaStore();
    return HttpResponse.json(toUtkastDto(entry));
  }),
  http.post(`${EKSPERTBISTAND_API_PATH}/:id/valider-deltaker`, async ({ params, request }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    const entry = skjemaStore.get(id);
    if (!entry || entry.status !== "utkast") {
      return HttpResponse.json({ message: "skjema ikke i utkast-status" }, { status: 409 });
    }
    let payload: ValiderDeltakerBody;
    try {
      payload = (await request.json()) as ValiderDeltakerBody;
    } catch {
      return HttpResponse.json({ message: "ugyldig payload" }, { status: 400 });
    }
    const mockFeil = mockValiderDeltakerFeil(payload.fnr);
    if (mockFeil) return mockFeil;
    entry.data = medDeltaker(entry.data ?? createEmptyInputs(), payload);
    entry.deltakerBekreftet = true;
    skjemaStore.set(id, entry);
    await persistSkjemaStore();
    return HttpResponse.json(toUtkastDto(entry));
  }),
  http.delete(`${EKSPERTBISTAND_API_PATH}/:id`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    const entry = skjemaStore.get(id);
    if (!entry || entry.status !== "utkast") {
      return HttpResponse.json({ message: "skjema ikke i utkast-status" }, { status: 409 });
    }
    skjemaStore.delete(id);
    await persistSkjemaStore();
    return new HttpResponse(null, { status: 204 });
  }),
  http.put(`${EKSPERTBISTAND_API_PATH}/:id`, async ({ params }) => {
    await ensureSkjemaStoreLoaded();
    const id = getParamValue(params.id);
    if (!id) {
      return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
    }
    const entry = skjemaStore.get(id);
    if (!entry || entry.status !== "utkast") {
      return HttpResponse.json({ message: "skjema ikke i utkast-status" }, { status: 409 });
    }
    // Som i backend: innsendingen bruker det lagrede utkastet.
    const payload = entry.data ?? createEmptyInputs();
    const ugyldig = ugyldigInput(payload);
    if (ugyldig) return ugyldig;
    const startdato = payload?.behovForBistand?.startdato;
    if (!isStrictIsoDate(startdato)) {
      return mockUgyldigInput("behovForBistand.startdato", "Startdato må være en gyldig dato.");
    }
    if (startdato < MOCK_MAKS_SATS_GYLDIG_FRA) {
      return mockUgyldigInput("behovForBistand.startdato", "Ingen sats gjelder for startdato.");
    }
    const kostnadString =
      typeof payload?.behovForBistand?.estimertKostnad === "string"
        ? payload.behovForBistand.estimertKostnad.trim()
        : "";
    const kostnad = /^\+?\d+$/.test(kostnadString) ? BigInt(kostnadString) : null;
    if (kostnad === null || kostnad <= 0n || kostnad > BigInt(MOCK_MAKS_SATS_BELOP)) {
      return mockUgyldigInput(
        "behovForBistand.estimertKostnad",
        `Søknadssummen må være et positivt heltall og kan ikke overstige ${MOCK_MAKS_SATS_BELOP} kr.`
      );
    }
    entry.status = "innsendt";
    entry.innsendtTidspunkt = nowIso();
    skjemaStore.set(id, entry);
    await persistSkjemaStore();
    return HttpResponse.json(toSkjemaDto(entry));
  }),
  http.get(
    `${EKSPERTBISTAND_TILSKUDDSBREV_HTML_PATH}/soknad/:skjemaId/tilskuddsbrev-html`,
    ({ params }) => {
      const skjemaId = getParamValue(params.skjemaId);
      if (!skjemaId) {
        return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
      }
      return HttpResponse.json(createMockTilskuddsbrevHtml());
    }
  ),
  http.get(
    `${EKSPERTBISTAND_TILSKUDDSBREV_HTML_PATH}/tilskuddsbrev/:tilsagnNummer/tilskuddsbrev-html`,
    ({ params }) => {
      const tilsagnNummer = getParamValue(params.tilsagnNummer);
      if (!tilsagnNummer) {
        return HttpResponse.json({ message: "ugyldig tilsagnNummer" }, { status: 400 });
      }
      return HttpResponse.json(createMockTilskuddsbrevHtml()[0]);
    }
  ),
  http.get(
    `${EKSPERTBISTAND_TILSKUDDSBREV_HTML_PATH}/soknad/:skjemaId/tilskuddsbrev-pdf`,
    ({ params }) => {
      const skjemaId = getParamValue(params.skjemaId);
      if (!skjemaId) {
        return HttpResponse.json({ message: "ugyldig id" }, { status: 400 });
      }
      return new HttpResponse(mockPdfBytes(), {
        headers: { "Content-Type": "application/pdf" },
      });
    }
  ),
  http.get(
    `${EKSPERTBISTAND_TILSKUDDSBREV_HTML_PATH}/tilskuddsbrev/:tilsagnNummer/tilskuddsbrev-pdf`,
    ({ params }) => {
      const tilsagnNummer = getParamValue(params.tilsagnNummer);
      if (!tilsagnNummer) {
        return HttpResponse.json({ message: "ugyldig tilsagnNummer" }, { status: 400 });
      }
      return new HttpResponse(mockPdfBytes(), {
        headers: { "Content-Type": "application/pdf" },
      });
    }
  ),
  http.get("https://login.ekstern.dev.nav.no/oauth2/session", () =>
    HttpResponse.json(loginSessionJson)
  ),
  http.get("/oauth2/session", () => HttpResponse.json(loginSessionJson)),
  http.get(SESSION_URL, () => HttpResponse.json(loginSessionJson)),
];
