import useSWR from "swr";
import type { PdfFil } from "../components/pdf";
import {
  SAKSBEHANDLING_FORELOPIG_VEDTAK_BREV_URL,
  SAKSBEHANDLING_FORELOPIG_VEDTAK_FORHANDSVISNING_URL,
} from "../utils/constants";
import type { HttpError } from "../utils/http";
import { hentLagretPdf, hentPdf, useObjectUrl, utenRevalidering } from "./usePdf";
import type { ForelopigVedtakInput } from "./useForelopigVedtak";

export type Mottaker = "deltaker" | "arbeidsgiver";

export const vedtaksbrevFilnavn = (mottaker: Mottaker, fattet: boolean) =>
  fattet ? `Vedtak - ${mottaker}.pdf` : `Foreløpig vedtak - ${mottaker}.pdf`;

type ForhandsvisningNokkel = [url: string, mottaker: Mottaker, body: string];
type LagretNokkel = [url: string, versjon: number];

const hentForhandsvisning = ([url, mottaker, body]: ForhandsvisningNokkel) =>
  hentPdf(`${url}?mottaker=${mottaker}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body,
  });

const hentLagret = ([url]: LagretNokkel) => hentLagretPdf(url);

function useForhandsvistBrev(sakId: string, mottaker: Mottaker, body: string) {
  const swr = useSWR<Blob, HttpError, ForhandsvisningNokkel>(
    [SAKSBEHANDLING_FORELOPIG_VEDTAK_FORHANDSVISNING_URL(sakId), mottaker, body],
    hentForhandsvisning,
    { ...utenRevalidering, shouldRetryOnError: false }
  );
  return useBrevFil(mottaker, false, swr);
}

function useLagretBrev(sakId: string, versjon: number, fattet: boolean, mottaker: Mottaker) {
  const swr = useSWR<Blob, HttpError, LagretNokkel>(
    [
      `${SAKSBEHANDLING_FORELOPIG_VEDTAK_BREV_URL(sakId, mottaker)}?visning=forhandsvisning`,
      versjon,
    ],
    hentLagret,
    { ...utenRevalidering, shouldRetryOnError: false }
  );
  return useBrevFil(mottaker, fattet, swr);
}

function useBrevFil(
  mottaker: Mottaker,
  fattet: boolean,
  { data, error, isLoading }: { data?: Blob; error?: HttpError; isLoading: boolean }
) {
  const url = useObjectUrl(data);
  const fil: PdfFil | undefined =
    data && url ? { url, filnavn: vedtaksbrevFilnavn(mottaker, fattet), innhold: data } : undefined;

  return { fil, error, isLoading: isLoading || (data !== undefined && !url) };
}

/**
 * Brevene til deltaker og arbeidsgiver for et foreløpig vedtak som ikke er sendt. Backend lager
 * PDF-ene fra [input] uten å lagre noe. Samme input gir samme SWR-nøkkel, så brevene hentes ikke
 * på nytt når saksbehandler går fram og tilbake mellom stegene.
 */
export function useVedtaksbrevForhandsvisning(sakId: string, input: ForelopigVedtakInput) {
  const body = JSON.stringify(input);
  return beggeBrev(
    useForhandsvistBrev(sakId, "deltaker", body),
    useForhandsvistBrev(sakId, "arbeidsgiver", body)
  );
}

/**
 * Brevene fra siste lagrede foreløpige vedtak. [versjon] er med i SWR-nøkkelen, så et nytt vedtak
 * ikke viser brevene fra forrige versjon fra cachen. [fattet] styrer bare filnavnet og er ikke med
 * i nøkkelen, så samme PDF gjenbrukes når beslutter fatter vedtaket.
 */
export function useLagredeVedtaksbrev(sakId: string, versjon: number, fattet: boolean) {
  return beggeBrev(
    useLagretBrev(sakId, versjon, fattet, "deltaker"),
    useLagretBrev(sakId, versjon, fattet, "arbeidsgiver")
  );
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
