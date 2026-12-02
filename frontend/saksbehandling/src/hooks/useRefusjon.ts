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
  "MOTTATT" | "KONTROLLERT" | "NY_INNSENDING_KREVES" | "TIL_BESLUTNING" | "GODKJENT";

export type Refusjonsutfall = "GODKJENN" | "GODKJENN_REDUSERT";

export type ForelopigRefusjonsvurderingInput =
  | { utfall: "GODKJENN" }
  | {
      utfall: "GODKJENN_REDUSERT";
      godkjentBelopKroner: number;
      begrunnelseArbeidsgiver: string;
    };

export const MAKS_BEGRUNNELSE_REFUSJON = 4000;

export type ForelopigRefusjonsvurdering = {
  versjon: number;
  utfall: Refusjonsutfall;
  godkjentBelopKroner: number;
  begrunnelseArbeidsgiver: string | null;
  innstiltAvIdent: string;
  innstiltAvNavn: string;
  sendtTidspunkt: string;
};

export type RefusjonRetur = {
  forelopigVurderingVersjon: number;
  aarsaker: ReturArsak[];
  forklaring: string;
  returnertAvNavn: string;
  tidspunkt: string;
};

export type Refusjonsvedtak = {
  forelopigVurderingVersjon: number;
  utfall: Refusjonsutfall;
  godkjentBelopKroner: number;
  fattetAvNavn: string;
  fattetTidspunkt: string;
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
        if (!mottatt && e instanceof HttpError && (e.status === 403 || e.status === 409)) {
          void mutate(url);
          void mutate(SAKSBEHANDLING_SAK_URL(sakId));
        }
        setError(
          mottatt
            ? "Nav har mottatt handlingen, men status kunne ikke bekreftes. Hent status på nytt."
            : innsending.feilmelding(e)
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
  const sendTilBeslutter = (krav: RefusjonStatusDto, input: ForelopigRefusjonsvurderingInput) =>
    utfoer(krav, {
      url: SAKSBEHANDLING_REFUSJON_FORELOPIG_VURDERING_URL(sakId, krav.refusjonskravId),
      body: input,
      erLagret: (lagret) => lagret.status === "TIL_BESLUTNING",
      feilmelding: (e) =>
        behandlingsfeil(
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
      erLagret: (lagret) => lagret.status === "GODKJENT",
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
