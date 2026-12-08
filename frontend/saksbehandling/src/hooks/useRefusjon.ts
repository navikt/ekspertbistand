import { useEffect, useRef, useState } from "react";
import useSWR, { useSWRConfig } from "swr";
import { useInnloggetAnsatt } from "../tilgang/useTilgang";
import { fetchJson } from "../utils/api";
import {
  SAKSBEHANDLING_REFUSJON_BESLUTTER_TILDELING_URL,
  SAKSBEHANDLING_REFUSJON_FORELOPIG_VURDERING_URL,
  SAKSBEHANDLING_REFUSJON_FORHANDSVISNING_URL,
  SAKSBEHANDLING_REFUSJON_KONTROLLERT_URL,
  SAKSBEHANDLING_REFUSJON_RETUR_URL,
  SAKSBEHANDLING_REFUSJON_URL,
  SAKSBEHANDLING_REFUSJON_VEDTAK_URL,
  SAKSBEHANDLING_REFUSJON_VURDERING_URL,
  SAKSBEHANDLING_SAKER_URL,
  SAKSBEHANDLING_SAK_URL,
  SAKSBEHANDLING_SAKSLOGG_URL,
} from "../utils/constants";
import { HttpError } from "../utils/http";
import { medFeilId, tilgangAvvistTekst } from "../utils/tilgangsfeil";
import type { ReturInput } from "./useBeslutning";
import type { ReturArsak } from "./useSak";
import type { SakerResponse } from "./useSaker";
import type { PdfFil } from "../components/pdf";
import { hentPdf, useObjectUrl } from "./usePdf";

export const REFUSJON_ÅRSAKER = {
  BELOP_MAA_JUSTERES: {
    label: "Justere beløp for refusjonskravet",
    kontrolltekst: "Beløpet i refusjonskravet stemmer med de dokumenterte utgiftene.",
  },
  DOKUMENT_IKKE_FAKTURA: {
    label: "Dokumentet er ikke en faktura",
    kontrolltekst: "Vedleggene er fakturaer som dokumenterer utgiftene til ekspertbistand.",
  },
  DOKUMENT_IKKE_LESELIG: {
    label: "Dokumentet er ikke leselig",
    kontrolltekst: "Vedleggene er leselige og av god kvalitet.",
  },
  ANNET: {
    label: "Annet",
    kontrolltekst:
      "For at vi skal kunne behandle refusjonskravet må du korrigere opplysningene. Vennligst send refusjonskravet på nytt og kontroller at vedleggene du laster opp er korrekte. Dokumentene må være leselige, relevante for refusjonskravet og inneholde nødvendig informasjon for at vi skal kunne behandle saken.",
  },
} as const;
export type RefusjonskravArsak = keyof typeof REFUSJON_ÅRSAKER;
export const REFUSJON_ÅRSAKSREKKEFØLGE = Object.keys(REFUSJON_ÅRSAKER) as RefusjonskravArsak[];
const REFUSJON_BESKJED =
  "For at vi skal kunne behandle refusjonskravet, må du korrigere opplysningene. Send refusjonskravet på nytt.";

export function refusjonBeskjed(arsaker: RefusjonskravArsak[]): string {
  const innledning = arsaker.includes("ANNET")
    ? REFUSJON_ÅRSAKER.ANNET.kontrolltekst
    : REFUSJON_BESKJED;
  const punkter = REFUSJON_ÅRSAKSREKKEFØLGE.filter(
    (arsak) => arsak !== "ANNET" && arsaker.includes(arsak)
  );
  return (
    innledning +
    (punkter.length
      ? `\n\nKontroller at:\n${punkter.map((arsak) => `- ${REFUSJON_ÅRSAKER[arsak].kontrolltekst}`).join("\n")}`
      : "")
  );
}

export type RefusjonskravStatus =
  "MOTTATT" | "KONTROLLERT" | "NY_INNSENDING_KREVES" | "TIL_BESLUTNING" | "GODKJENT" | "AVSLATT";

export type Refusjonsutfall = "GODKJENN" | "GODKJENN_REDUSERT" | "AVSLAA";

export type ForelopigRefusjonsvurderingInput =
  | {
      utfall: "GODKJENN";
      forhandsvarselId: string | null;
      arbeidsgiverSvarId: string | null;
    }
  | {
      utfall: "GODKJENN_REDUSERT";
      godkjentBelopKroner: number;
      begrunnelseArbeidsgiver: string;
      forhandsvarselId: string | null;
      arbeidsgiverSvarId: string | null;
    }
  | {
      utfall: "AVSLAA";
      begrunnelseArbeidsgiver: string;
      forhandsvarselId: string | null;
      arbeidsgiverSvarId: string | null;
    };

export const MAKS_BEGRUNNELSE_REFUSJON = 4000;

type ForelopigRefusjonsvurderingGrunnlag = {
  versjon: number;
  forhandsvarselId?: string | null;
  arbeidsgiverSvarId?: string | null;
  innstiltAvIdent: string;
  innstiltAvNavn: string;
  sendtTidspunkt: string;
};

export type ForelopigRefusjonsvurdering = ForelopigRefusjonsvurderingGrunnlag & {
  utfall: Refusjonsutfall;
  godkjentBelopKroner: number;
  begrunnelseArbeidsgiver: string | null;
};

export type RefusjonRetur = {
  forelopigVurderingVersjon: number;
  aarsaker: ReturArsak[];
  forklaring: string;
  returnertAvNavn: string;
  tidspunkt: string;
};

type RefusjonsvedtakGrunnlag = {
  forelopigVurderingVersjon: number;
  fattetAvNavn: string;
  fattetTidspunkt: string;
};

export type Refusjonsvedtak = RefusjonsvedtakGrunnlag & {
  utfall: Refusjonsutfall;
  godkjentBelopKroner: number;
  begrunnelseArbeidsgiver?: string | null;
};

export type RefusjonsforhandsvarselStatus = "IKKE_SENDT" | "BESTILT" | "SENDT" | "FEILET";

export type Refusjonsforhandsvarsel = {
  id: string | null;
  status: RefusjonsforhandsvarselStatus;
  begrunnelseArbeidsgiver: string | null;
  sendtTidspunkt: string | null;
  svarfrist: string | null;
  journalfoert: boolean;
  varslet: boolean;
  kanSvare: boolean;
  stengtArsak: string | null;
  svar: null | {
    id: string;
    tekst: string;
    innsendtTidspunkt: string;
    vedlegg: Array<{ id: string; filnavn: string }>;
  };
};

export type RefusjonStatusDto = {
  refusjonskravId: string;
  status: RefusjonskravStatus;
  arsaker: RefusjonskravArsak[];
  begrunnelse: string | null;
  vurdertAvIdent: string | null;
  vurdertAvNavn: string | null;
  vurdertTidspunkt: string | null;
  belopKroner: number;
  opprettet: string;
  kontonummer: string | null;
  /** Innvilget beløp fra vedtaket på søknaden. */
  innvilgetBelopKroner: number | null;
  /** Beslutter på kravet. Søknadens beslutter står på saken. */
  beslutterIdent: string | null;
  beslutterNavn: string | null;
  kanTildeleMegSomBeslutter: boolean;
  forelopigVurdering: ForelopigRefusjonsvurdering | null;
  sisteRetur: RefusjonRetur | null;
  vedtak: Refusjonsvedtak | null;
  vedlegg: {
    id: string;
    filnavn: string;
    storrelse: number;
  }[];
};

export function useRefusjon(sakId: string, enabled: boolean) {
  const { data, error, isLoading } = useSWR<RefusjonStatusDto, HttpError>(
    enabled && sakId ? SAKSBEHANDLING_REFUSJON_URL(sakId) : null,
    { revalidateOnFocus: false }
  );

  return { refusjon: data ?? null, error, isLoading };
}

const refusjonsforhandsvarselUrl = (sakId: string, kravId: string) =>
  `${SAKSBEHANDLING_REFUSJON_URL(sakId)}/${encodeURIComponent(kravId)}/forhandsvarsel`;

const refusjonsforhandsvarselSvarvedleggUrl = (sakId: string, kravId: string, vedleggId: string) =>
  `${refusjonsforhandsvarselUrl(sakId, kravId)}/svar/vedlegg/${encodeURIComponent(vedleggId)}`;

export function useRefusjonsforhandsvarsel(sakId: string, kravId: string, enabled: boolean) {
  const url = enabled && sakId && kravId ? refusjonsforhandsvarselUrl(sakId, kravId) : null;
  const { data, error, isLoading, mutate } = useSWR<Refusjonsforhandsvarsel, HttpError>(url, {
    revalidateOnFocus: false,
  });

  return {
    forhandsvarsel: data ?? null,
    error,
    isLoading,
    hentStatusPåNytt: () => (url ? mutate() : Promise.resolve(undefined)),
  };
}

function forhandsvarselFeilmelding(error: unknown): string {
  if (error instanceof HttpError) {
    switch (error.status) {
      case 400:
        return "Skriv en begrunnelse på mellom 1 og 4 000 tegn.";
      case 403:
        return "Du har ikke tilgang til å sende forhåndsvarsel i denne saken.";
      case 404:
        return "Vi fant ikke refusjonskravet. Last siden på nytt.";
      case 409:
        return "Grunnlaget er endret. Last siden på nytt før du prøver igjen.";
      case 503:
        return "Tjenesten er midlertidig utilgjengelig. Prøv igjen om litt.";
    }
  }
  return "Kunne ikke sende forhåndsvarselet. Prøv igjen senere.";
}

const FORHANDSVARSEL_POLL_MS = 500;
const FORHANDSVARSEL_POLL_FORSOK = 20;

export function useRefusjonsforhandsvarselHandling(sakId: string, kravId: string) {
  const { mutate } = useSWRConfig();
  const [isSaving, setIsSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [erMottatt, setErMottatt] = useState(false);
  const controller = useRef<AbortController | null>(null);
  const url = refusjonsforhandsvarselUrl(sakId, kravId);
  useEffect(() => () => controller.current?.abort(), []);

  const oppdaterCache = async (forhandsvarsel: Refusjonsforhandsvarsel) => {
    await Promise.all([
      mutate(url, forhandsvarsel, { revalidate: false }),
      mutate(SAKSBEHANDLING_REFUSJON_URL(sakId)),
      mutate(SAKSBEHANDLING_SAK_URL(sakId)),
      mutate(SAKSBEHANDLING_SAKSLOGG_URL(sakId)),
      mutate(SAKSBEHANDLING_SAKER_URL),
    ]);
  };

  const polleStatus = async (signal: AbortSignal) => {
    for (let forsøk = 0; forsøk < FORHANDSVARSEL_POLL_FORSOK; forsøk++) {
      const lagret = await fetchJson<Refusjonsforhandsvarsel>(url, { signal });
      if (!lagret) throw new Error("Statusen for forhåndsvarselet mangler");
      await mutate(url, lagret, { revalidate: false });
      if (lagret.status === "SENDT" && lagret.id && lagret.sendtTidspunkt && lagret.svarfrist) {
        await oppdaterCache(lagret);
        setErMottatt(false);
        return true;
      }
      if (lagret.status === "FEILET") {
        await mutate(url, lagret, { revalidate: false });
        setErMottatt(false);
        setError("Forhåndsvarselet ble ikke sendt. Du kan prøve igjen.");
        return false;
      }
      await vent(FORHANDSVARSEL_POLL_MS, signal);
    }
    setErMottatt(true);
    setError("Nav har mottatt bestillingen, men lagringen er ikke bekreftet. Hent status på nytt.");
    return false;
  };

  const kjoer = async (begrunnelseArbeidsgiver?: string) => {
    if (controller.current || !sakId || !kravId) return false;
    const abort = new AbortController();
    controller.current = abort;
    let mottatt = begrunnelseArbeidsgiver === undefined;
    setIsSaving(true);
    setError(null);
    try {
      if (begrunnelseArbeidsgiver !== undefined) {
        await fetchJson(url, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ begrunnelseArbeidsgiver }),
          signal: abort.signal,
        });
        mottatt = true;
        setErMottatt(true);
      }
      return await polleStatus(abort.signal);
    } catch (e) {
      if (!abort.signal.aborted) {
        setErMottatt(mottatt);
        setError(
          mottatt
            ? "Nav har mottatt bestillingen, men status kunne ikke bekreftes. Hent status på nytt."
            : forhandsvarselFeilmelding(e)
        );
        if (!mottatt && e instanceof HttpError && (e.status === 403 || e.status === 409)) {
          void mutate(url);
        }
      }
      return false;
    } finally {
      if (!abort.signal.aborted) setIsSaving(false);
      controller.current = null;
    }
  };

  return {
    bestill: (begrunnelseArbeidsgiver: string) => kjoer(begrunnelseArbeidsgiver),
    hentStatusPåNytt: () => kjoer(),
    isSaving,
    error,
    erMottatt,
  };
}

const FORHANDSVARSEL_FILNAVN = "Forhåndsvarsel om avslag - refusjon.pdf";

export function useRefusjonsforhandsvarselForhandsvisning(sakId: string, kravId: string) {
  const [blob, setBlob] = useState<Blob>();
  const [error, setError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const controller = useRef<AbortController | null>(null);
  useEffect(() => () => controller.current?.abort(), []);
  const url = useObjectUrl(blob);
  const fil: PdfFil | undefined =
    blob && url ? { url, innhold: blob, filnavn: FORHANDSVARSEL_FILNAVN } : undefined;

  const nullstill = () => {
    controller.current?.abort();
    controller.current = null;
    setBlob(undefined);
    setError(null);
    setIsLoading(false);
  };

  const forhandsvis = async (begrunnelseArbeidsgiver: string) => {
    controller.current?.abort();
    const abort = new AbortController();
    controller.current = abort;
    setBlob(undefined);
    setError(null);
    setIsLoading(true);
    try {
      const pdf = await hentPdf(`${refusjonsforhandsvarselUrl(sakId, kravId)}/forhandsvisning`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ begrunnelseArbeidsgiver }),
        signal: abort.signal,
      });
      if (abort.signal.aborted) return false;
      setBlob(pdf);
      return true;
    } catch (e) {
      if (!abort.signal.aborted) {
        setError(
          e instanceof HttpError && e.status === 503
            ? "Kunne ikke lage brevet. Prøv igjen."
            : forhandsvarselFeilmelding(e)
        );
      }
      return false;
    } finally {
      if (!abort.signal.aborted) {
        setIsLoading(false);
        controller.current = null;
      }
    }
  };

  return { fil, error, isLoading, forhandsvis, nullstill };
}

export function useRefusjonsforhandsvarselBrev(sakId: string, kravId: string, enabled: boolean) {
  const [blob, setBlob] = useState<Blob>();
  const [error, setError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const url = useObjectUrl(blob);
  const fil: PdfFil | undefined =
    blob && url ? { url, innhold: blob, filnavn: FORHANDSVARSEL_FILNAVN } : undefined;

  useEffect(() => {
    if (!enabled || !sakId || !kravId) {
      setBlob(undefined);
      setError(null);
      setIsLoading(false);
      return;
    }
    const abort = new AbortController();
    setBlob(undefined);
    setError(null);
    setIsLoading(true);
    void hentPdf(`${refusjonsforhandsvarselUrl(sakId, kravId)}/brev`, { signal: abort.signal })
      .then((pdf) => {
        if (!abort.signal.aborted) setBlob(pdf);
      })
      .catch((e: unknown) => {
        if (!abort.signal.aborted) {
          setError(
            e instanceof HttpError && e.status === 503
              ? "Tjenesten er midlertidig utilgjengelig. Prøv igjen om litt."
              : "Kunne ikke hente forhåndsvarselet."
          );
        }
      })
      .finally(() => {
        if (!abort.signal.aborted) setIsLoading(false);
      });
    return () => abort.abort();
  }, [enabled, sakId, kravId]);

  return { fil, error, isLoading };
}

export const refusjonsforhandsvarselSvarvedleggFilUrl = refusjonsforhandsvarselSvarvedleggUrl;

function vurderingsfeil(error: unknown): string {
  if (error instanceof HttpError) {
    if (error.status === 400) return "Velg minst én årsak og prøv igjen.";
    if (error.status === 403) return "Du har ikke tilgang til å vurdere refusjonskravet.";
    if (error.status === 404) return "Vi fant ikke refusjonskravet. Last siden på nytt.";
    if (error.status === 409)
      return "Saken eller refusjonskravet er endret. Last siden på nytt før du prøver igjen.";
  }
  return "Kunne ikke lagre vurderingen av refusjonskravet. Prøv igjen senere.";
}

export const SLUTTRAPPORT_IKKE_BEKREFTET_TEKST =
  "Sluttrapporten må være bekreftet før refusjonskravet kan godkjennes.";

function feilmelding409(kode: string | undefined): string {
  switch (kode) {
    case "SAK_UGYLDIG_STATUS":
      return "Saken har endret status. Last siden på nytt før du prøver igjen.";
    case "SAK_UGYLDIG_KILDE":
      return "Saken behandles i Arena, og refusjonskravet kan ikke behandles her.";
    case "REFUSJONSKRAV_ENDRET":
    case "REFUSJONSKRAV_ALLEREDE_VURDERT":
      return "Refusjonskravet er endret. Last siden på nytt for å se status.";
    case "SLUTTRAPPORT_IKKE_BEKREFTET":
      return SLUTTRAPPORT_IKKE_BEKREFTET_TEKST;
    case "BELOP_OVER_TILSKUDD":
      return "Beløpet som skal godkjennes er høyere enn tilskuddet, eller saken mangler innvilget tilskudd.";
    case "REFUSJONSVURDERING_ENDRET":
      return "Den foreløpige vurderingen er endret. Les gjennom den nye før du tar stilling.";
    case "REFUSJONSVURDERINGSGRUNNLAG_ENDRET":
    case "REFUSJONSVURDERING_GRUNNLAG_ENDRET":
      return "Grunnlaget er endret. Hent status på nytt og lag en ny forhåndsvisning før du sender.";
    default:
      return "Refusjonskravet kan ikke behandles nå. Last siden på nytt og prøv igjen.";
  }
}

function behandlingsfeil(e: unknown, standard: string, standard403: string): string {
  if (e instanceof HttpError) {
    switch (e.status) {
      case 400:
        return "Kontroller opplysningene og prøv igjen.";
      case 403:
        if (e.kode === "BESLUTTER_INHABIL") {
          return "Du sendte den foreløpige vurderingen og kan ikke være beslutter på refusjonskravet.";
        }
        return medFeilId(tilgangAvvistTekst(e, standard403), e);
      case 404:
        return "Vi fant ikke refusjonskravet. Last siden på nytt.";
      case 409:
        return feilmelding409(e.kode);
      case 503:
        return "Vi kunne ikke sjekke tilgangen din akkurat nå. Prøv igjen om litt.";
    }
  }
  return standard;
}

const vent = (ms: number, signal: AbortSignal) =>
  new Promise<void>((resolve, reject) => {
    const avbryt = () => {
      clearTimeout(timer);
      reject(new DOMException("Avbrutt", "AbortError"));
    };
    const timer = setTimeout(() => {
      signal.removeEventListener("abort", avbryt);
      resolve();
    }, ms);
    signal.addEventListener("abort", avbryt, { once: true });
  });

type Innsending = {
  url: string;
  body?: object;
  /** Kravet er lagret slik handlingen skulle gi. */
  erLagret: (lagret: RefusjonStatusDto) => boolean;
  feilmelding: (e: unknown) => string;
  onGrunnlagEndret?: () => void | Promise<unknown>;
};

/**
 * Sender en handling på refusjonskravet. API-et svarer 202 før handleren har lagret, så hooken
 * henter kravet til det har fått ny status, og oppdaterer så sak, krav, liste og sakslogg.
 */
function useRefusjonshandling(sakId: string) {
  const { mutate } = useSWRConfig();
  const [isSaving, setIsSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // URL-en til handlingen som fikk 202, men ikke er bekreftet lagret. Da hentes bare status på nytt.
  const [mottattUrl, setMottattUrl] = useState<string | null>(null);
  const controller = useRef<AbortController | null>(null);
  useEffect(() => () => controller.current?.abort(), []);

  const utfoer = async (krav: RefusjonStatusDto, innsending: Innsending) => {
    if (controller.current) return false;
    const abort = new AbortController();
    controller.current = abort;
    setIsSaving(true);
    setError(null);
    let mottatt = mottattUrl === innsending.url;
    const url = SAKSBEHANDLING_REFUSJON_URL(sakId);
    try {
      if (!mottatt) {
        await fetchJson(innsending.url, {
          method: "POST",
          ...(innsending.body
            ? {
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(innsending.body),
              }
            : {}),
          signal: abort.signal,
        });
        mottatt = true;
        setMottattUrl(innsending.url);
      }
      for (let forsøk = 0; forsøk < 20; forsøk++) {
        const lagret = await fetchJson<RefusjonStatusDto>(url, { signal: abort.signal });
        if (lagret?.refusjonskravId === krav.refusjonskravId && innsending.erLagret(lagret)) {
          await Promise.all([
            mutate(url, lagret, { revalidate: false }),
            mutate(SAKSBEHANDLING_SAK_URL(sakId)),
            mutate(SAKSBEHANDLING_SAKSLOGG_URL(sakId)),
            mutate(SAKSBEHANDLING_SAKER_URL),
            mutate(refusjonsforhandsvarselUrl(sakId, krav.refusjonskravId)),
          ]);
          setMottattUrl(null);
          return true;
        }
        if (lagret?.refusjonskravId !== krav.refusjonskravId)
          throw new Error("Refusjonskravet er endret");
        await vent(500, abort.signal);
      }
      setError("Nav har mottatt handlingen, men lagringen er ikke bekreftet. Hent status på nytt.");
    } catch (e) {
      if (!abort.signal.aborted) {
        let grunnlagsoppdateringFeilet = false;
        if (!mottatt && e instanceof HttpError && (e.status === 403 || e.status === 409)) {
          if (e.status === 409) {
            try {
              await innsending.onGrunnlagEndret?.();
            } catch {
              grunnlagsoppdateringFeilet = true;
            }
          }
          void mutate(url);
          void mutate(SAKSBEHANDLING_SAK_URL(sakId));
        }
        setError(
          mottatt
            ? "Nav har mottatt handlingen, men status kunne ikke bekreftes. Hent status på nytt."
            : innsending.feilmelding(e) +
                (grunnlagsoppdateringFeilet
                  ? " Kunne ikke hente oppdatert grunnlag. Last siden på nytt før du prøver igjen."
                  : "")
        );
      }
    } finally {
      if (!abort.signal.aborted) setIsSaving(false);
      controller.current = null;
    }
    return false;
  };

  const nullstillFeil = () => setError(null);

  return { utfoer, isSaving, error, erMottatt: mottattUrl !== null, nullstillFeil };
}

export function useRefusjonVurdering(sakId: string) {
  const { utfoer, isSaving, error, erMottatt } = useRefusjonshandling(sakId);
  const vurder = (krav: RefusjonStatusDto, arsaker: RefusjonskravArsak[]) =>
    utfoer(krav, {
      url: SAKSBEHANDLING_REFUSJON_VURDERING_URL(sakId, krav.refusjonskravId),
      body: { arsaker },
      erLagret: (lagret) => lagret.status === "NY_INNSENDING_KREVES",
      feilmelding: vurderingsfeil,
    });
  return { vurder, isSaving, error, erMottatt };
}

/** Saksbehandler bekrefter at refusjonskravet kan behandles med dokumentasjonen som er mottatt. */
export function useRefusjonKontroll(sakId: string) {
  const { utfoer, isSaving, error, erMottatt } = useRefusjonshandling(sakId);
  const kontroller = (krav: RefusjonStatusDto) =>
    utfoer(krav, {
      url: SAKSBEHANDLING_REFUSJON_KONTROLLERT_URL(sakId, krav.refusjonskravId),
      erLagret: (lagret) => lagret.status === "KONTROLLERT",
      feilmelding: (e) =>
        behandlingsfeil(
          e,
          "Kunne ikke lagre kontrollen av refusjonskravet. Prøv igjen senere.",
          "Du har ikke tilgang til å vurdere refusjonskravet."
        ),
    });
  return { kontroller, isSaving, error, erMottatt };
}

/** Saksbehandler sender foreløpig vurdering av refusjonskravet til beslutter. */
export function useForelopigRefusjonsvurdering(sakId: string) {
  const { utfoer, isSaving, error, erMottatt } = useRefusjonshandling(sakId);
  const sendTilBeslutter = (
    krav: RefusjonStatusDto,
    input: ForelopigRefusjonsvurderingInput,
    onGrunnlagEndret?: () => void
  ) =>
    utfoer(krav, {
      url: SAKSBEHANDLING_REFUSJON_FORELOPIG_VURDERING_URL(sakId, krav.refusjonskravId),
      body: input,
      erLagret: (lagret) => lagret.status === "TIL_BESLUTNING",
      onGrunnlagEndret,
      feilmelding: (e) =>
        e instanceof HttpError && e.status === 409
          ? "Grunnlaget er endret. Hent status på nytt og lag en ny forhåndsvisning før du sender."
          : behandlingsfeil(
              e,
              "Kunne ikke sende refusjonskravet til beslutter. Prøv igjen senere.",
              "Du har ikke tilgang til å vurdere refusjonskravet."
            ),
    });
  return { sendTilBeslutter, isSaving, error, erMottatt };
}

export const refusjonsbrevFilnavn = (fattet: boolean) =>
  fattet ? "Vedtak - refusjon.pdf" : "Foreløpig vurdering - refusjon.pdf";

export function useRefusjonsvurderingForhandsvisning(sakId: string, kravId: string) {
  const [blob, setBlob] = useState<Blob>();
  const [error, setError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const controller = useRef<AbortController | null>(null);
  useEffect(() => () => controller.current?.abort(), []);
  const url = useObjectUrl(blob);
  const fil: PdfFil | undefined =
    blob && url ? { url, innhold: blob, filnavn: refusjonsbrevFilnavn(false) } : undefined;

  const nullstill = () => {
    controller.current?.abort();
    controller.current = null;
    setBlob(undefined);
    setError(null);
    setIsLoading(false);
  };

  const forhandsvis = async (input: ForelopigRefusjonsvurderingInput) => {
    controller.current?.abort();
    const abort = new AbortController();
    controller.current = abort;
    setBlob(undefined);
    setError(null);
    setIsLoading(true);
    try {
      const pdf = await hentPdf(SAKSBEHANDLING_REFUSJON_FORHANDSVISNING_URL(sakId, kravId), {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(input),
        signal: abort.signal,
      });
      if (abort.signal.aborted) return false;
      setBlob(pdf);
      return true;
    } catch (e) {
      if (!abort.signal.aborted) {
        setError(
          e instanceof HttpError && e.status === 503
            ? "Kunne ikke lage brevet. Prøv igjen."
            : e instanceof HttpError && e.status === 409
              ? "Grunnlaget er endret. Hent status på nytt og lag en ny forhåndsvisning."
              : behandlingsfeil(
                  e,
                  "Kunne ikke lage brevet. Prøv igjen.",
                  "Du har ikke tilgang til å forhåndsvise brevet."
                )
        );
      }
      return false;
    } finally {
      if (!abort.signal.aborted) {
        setIsLoading(false);
        controller.current = null;
      }
    }
  };

  return { fil, error, isLoading, forhandsvis, nullstill };
}

/** Beslutter godkjenner eller returnerer den foreløpige vurderingen av refusjonskravet. */
export function useRefusjonBeslutning(sakId: string) {
  const { utfoer, isSaving, error, nullstillFeil } = useRefusjonshandling(sakId);
  const standard403 = "Du har ikke tilgang til å beslutte refusjonskravet.";

  const godkjenn = (krav: RefusjonStatusDto, forelopigVurderingVersjon: number) =>
    utfoer(krav, {
      url: SAKSBEHANDLING_REFUSJON_VEDTAK_URL(sakId, krav.refusjonskravId),
      body: { forelopigVurderingVersjon },
      erLagret: (lagret) =>
        lagret.status === (krav.forelopigVurdering?.utfall === "AVSLAA" ? "AVSLATT" : "GODKJENT"),
      feilmelding: (e) => behandlingsfeil(e, "Kunne ikke godkjenne refusjonskravet.", standard403),
    });

  const returner = (krav: RefusjonStatusDto, input: ReturInput) =>
    utfoer(krav, {
      url: SAKSBEHANDLING_REFUSJON_RETUR_URL(sakId, krav.refusjonskravId),
      body: {
        forelopigVurderingVersjon: input.forelopigVedtakVersjon,
        aarsaker: input.aarsaker,
        forklaring: input.forklaring,
      },
      erLagret: (lagret) => lagret.status === "KONTROLLERT",
      feilmelding: (e) =>
        behandlingsfeil(e, "Kunne ikke sende refusjonskravet i retur.", standard403),
    });

  return {
    godkjenn,
    returner,
    isSaving,
    error: error ? new Error(error) : null,
    nullstillFeil,
  };
}

// API-et svarer 202 før handleren har lagret beslutteren (EventManager poller hvert 100. ms).
const REVALIDER_ETTER_MS = 500;

/**
 * Tildeler innlogget beslutter refusjonskravet. Uten krav-ID (fra lista) hentes nyeste krav først.
 * Oppdaterer lista og kravet lokalt, og henter dem på nytt etter litt.
 */
export function useRefusjonBeslutterTildeling(
  sakId: string,
  { onError }: { onError?: (error: Error) => void } = {}
) {
  const { mutate } = useSWRConfig();
  const innloggetAnsatt = useInnloggetAnsatt();
  const [isSaving, setIsSaving] = useState(false);
  const [error, setError] = useState<Error | null>(null);
  const refusjonUrl = SAKSBEHANDLING_REFUSJON_URL(sakId);

  const revalider = () =>
    Promise.all([
      mutate(SAKSBEHANDLING_SAKER_URL),
      mutate(refusjonUrl),
      mutate(SAKSBEHANDLING_SAK_URL(sakId)),
      mutate(SAKSBEHANDLING_SAKSLOGG_URL(sakId)),
    ]);

  const tildelMeg = async (refusjonskravId?: string) => {
    setIsSaving(true);
    setError(null);
    try {
      const kravId =
        refusjonskravId ?? (await fetchJson<RefusjonStatusDto>(refusjonUrl))?.refusjonskravId;
      if (!kravId) throw new Error("Fant ikke refusjonskravet");
      await fetchJson(SAKSBEHANDLING_REFUSJON_BESLUTTER_TILDELING_URL(sakId, kravId), {
        method: "POST",
      });
      if (innloggetAnsatt) {
        const beslutter = {
          beslutterIdent: innloggetAnsatt.id,
          beslutterNavn: innloggetAnsatt.navn,
          kanTildeleMegSomBeslutter: false,
        };
        await mutate<SakerResponse>(
          SAKSBEHANDLING_SAKER_URL,
          (liste) =>
            liste && {
              ...liste,
              saker: liste.saker.map((s) =>
                s.sakId === sakId && s.oppgavetype === "REFUSJON_BESLUTTER"
                  ? { ...s, ...beslutter }
                  : s
              ),
            },
          { revalidate: false }
        );
        await mutate<RefusjonStatusDto>(
          refusjonUrl,
          (krav) => (krav && krav.refusjonskravId === kravId ? { ...krav, ...beslutter } : krav),
          { revalidate: false }
        );
      }
      setTimeout(() => void revalider(), REVALIDER_ETTER_MS);
      return true;
    } catch (e) {
      void revalider();
      const feil = new Error(
        behandlingsfeil(
          e,
          "Kunne ikke tildele deg refusjonskravet.",
          "Du har ikke tilgang til å beslutte refusjonskravet."
        )
      );
      setError(feil);
      onError?.(feil);
      return false;
    } finally {
      setIsSaving(false);
    }
  };

  return { tildelMeg, isSaving, error };
}
