import { useState } from "react";
import useSWR, { useSWRConfig } from "swr";
import type { PdfFil } from "../components/pdf";
import { useInnloggetAnsatt } from "../tilgang/useTilgang";
import { fetchJson } from "../utils/api";
import {
  SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_BREV_URL,
  SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_FORHANDSVISNING_URL,
  SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_URL,
  SAKSBEHANDLING_SAKSLOGG_URL,
  SAKSBEHANDLING_SAK_URL,
} from "../utils/constants";
import { HttpError } from "../utils/http";
import { hentLagretPdf, hentPdf, useObjectUrl, utenRevalidering } from "./usePdf";
import type { AvsluttUtenVedtak, AvsluttUtenVedtakArsak, SakDetaljer } from "./useSak";
import type { Mottaker } from "./useVedtaksbrev";

// Handleren skriver sakslogglinjen kort tid etter 202 (EventManager poller hvert 100. ms).
const REVALIDER_LOGG_ETTER_MS = 500;

/** Request-kroppen til `POST …/avslutt-uten-vedtak` og `…/forhandsvisning`. */
export type AvsluttUtenVedtakInput = {
  arsak: AvsluttUtenVedtakArsak;
  tekstDeltaker: string;
  tekstArbeidsgiver: string;
};

export const informasjonsbrevFilnavn = (mottaker: Mottaker) =>
  `Informasjonsbrev til ${mottaker}.pdf`;

function feilmelding409(kode: string | undefined) {
  switch (kode) {
    case "SAK_UGYLDIG_STATUS":
      return "Saken har endret status og kan ikke lenger avsluttes uten vedtak.";
    case "SAK_UGYLDIG_KILDE":
      return "Saken behandles i Arena, og kan ikke avsluttes her.";
    default:
      return "Saken kan ikke avsluttes nå.";
  }
}

function feilmelding(e: unknown): Error {
  if (e instanceof HttpError) {
    switch (e.status) {
      case 400:
        return new Error(e.message);
      case 403:
        return new Error(e.begrunnelse ?? "Du har ikke tilgang til å avslutte denne saken.");
      case 409:
        return new Error(feilmelding409(e.kode));
      case 503:
        return new Error("Vi kunne ikke sjekke tilgangen din akkurat nå. Prøv igjen om litt.");
    }
  }
  return new Error("Kunne ikke avslutte saken.");
}

export function useAvsluttUtenVedtak(sakId: string) {
  const { mutate } = useSWRConfig();
  const innloggetAnsatt = useInnloggetAnsatt();
  const [isSaving, setIsSaving] = useState(false);
  const [error, setError] = useState<Error | null>(null);

  const sakUrl = SAKSBEHANDLING_SAK_URL(sakId);

  const avslutt = async (input: AvsluttUtenVedtakInput) => {
    setIsSaving(true);
    setError(null);

    try {
      await fetchJson(SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_URL(sakId), {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(input),
      });

      // 202: eventen er publisert og lagres snart av handleren. Vis saken som avsluttet uten å
      // revalidere, så vi ikke henter saken før handleren har kjørt.
      await mutate<SakDetaljer>(
        sakUrl,
        (sak) => {
          if (!sak) return sak;
          const avsluttUtenVedtak: AvsluttUtenVedtak = {
            ...input,
            avsluttetAvNavn: innloggetAnsatt?.navn ?? "",
            tidspunkt: new Date().toISOString(),
          };
          return { ...sak, status: input.arsak, avsluttUtenVedtak };
        },
        { revalidate: false }
      );
      setTimeout(() => void mutate(SAKSBEHANDLING_SAKSLOGG_URL(sakId)), REVALIDER_LOGG_ETTER_MS);
      return true;
    } catch (e) {
      // 403 og 409 betyr at saken har endret seg (f.eks. tatt av en kollega). Hent den på nytt.
      if (e instanceof HttpError && (e.status === 403 || e.status === 409)) {
        void mutate(sakUrl);
      }
      setError(feilmelding(e));
      return false;
    } finally {
      setIsSaving(false);
    }
  };

  return { avslutt, isSaving, error };
}

type ForhandsvisningNokkel = [url: string, mottaker: Mottaker, body: string];

const hentForhandsvisning = ([url, mottaker, body]: ForhandsvisningNokkel) =>
  hentPdf(`${url}?mottaker=${mottaker}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body,
  });

function useForhandsvistBrev(sakId: string, mottaker: Mottaker, body: string) {
  const swr = useSWR<Blob, HttpError, ForhandsvisningNokkel>(
    [SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_FORHANDSVISNING_URL(sakId), mottaker, body],
    hentForhandsvisning,
    { ...utenRevalidering, shouldRetryOnError: false }
  );
  return useBrevFil(mottaker, swr);
}

function useLagretBrev(sakId: string, mottaker: Mottaker) {
  const swr = useSWR<Blob, HttpError, string>(
    `${SAKSBEHANDLING_AVSLUTT_UTEN_VEDTAK_BREV_URL(sakId, mottaker)}?visning=forhandsvisning`,
    hentLagretPdf,
    { ...utenRevalidering, shouldRetryOnError: false }
  );
  return useBrevFil(mottaker, swr);
}

function useBrevFil(
  mottaker: Mottaker,
  { data, error, isLoading }: { data?: Blob; error?: HttpError; isLoading: boolean }
) {
  const url = useObjectUrl(data);
  const fil: PdfFil | undefined =
    data && url ? { url, filnavn: informasjonsbrevFilnavn(mottaker), innhold: data } : undefined;

  return { fil, error, isLoading: isLoading || (data !== undefined && !url) };
}

type BrevFil = ReturnType<typeof useBrevFil>;

function beggeBrev(deltaker: BrevFil, arbeidsgiver: BrevFil) {
  return {
    deltaker: deltaker.fil,
    arbeidsgiver: arbeidsgiver.fil,
    isLoading: deltaker.isLoading || arbeidsgiver.isLoading,
    error: deltaker.error ?? arbeidsgiver.error,
  };
}

/** Brevene backend lager fra [input] uten å lagre noe. */
export function useAvsluttUtenVedtakBrevForhandsvisning(
  sakId: string,
  input: AvsluttUtenVedtakInput
) {
  const body = JSON.stringify(input);
  return beggeBrev(
    useForhandsvistBrev(sakId, "deltaker", body),
    useForhandsvistBrev(sakId, "arbeidsgiver", body)
  );
}

/** Brevene fra den lagrede avslutningen. En sak avsluttes bare én gang, så URL-en er nok som nøkkel. */
export function useLagredeAvsluttUtenVedtakBrev(sakId: string) {
  return beggeBrev(useLagretBrev(sakId, "deltaker"), useLagretBrev(sakId, "arbeidsgiver"));
}
