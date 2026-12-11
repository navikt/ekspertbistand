import { useEffect, useState } from "react";
import { HttpError, parseErrorPayload } from "../utils/http";

export async function hentPdf(url: string, init?: RequestInit): Promise<Blob> {
  const response = await fetch(url, {
    ...init,
    headers: { ...init?.headers, Accept: "application/pdf" },
  });
  if (!response.ok) {
    const { message, begrunnelse, kode, feilId } = await parseErrorPayload(response);
    throw new HttpError(message ?? `Kunne ikke lage brev (${response.status}).`, {
      status: response.status,
      begrunnelse,
      kode,
      feilId,
    });
  }
  return response.blob();
}

export function useObjectUrl(blob: Blob | undefined) {
  const [url, setUrl] = useState<{ blob: Blob; url: string }>();

  useEffect(() => {
    if (!blob) return;
    const objectUrl = URL.createObjectURL(blob);
    setUrl({ blob, url: objectUrl });
    return () => URL.revokeObjectURL(objectUrl);
  }, [blob]);

  return url && url.blob === blob ? url.url : undefined;
}

// Handlerne lagrer brevgrunnlaget kort tid etter 202 (EventManager poller hvert 100. ms), så GET
// kan gi 404 rett etter innsending.
const MAKS_FORSOK_VED_404 = 5;
const VENT_FOR_NYTT_FORSOK_MS = 300;

/** Henter et lagret brev, og prøver igjen med økende ventetid så lenge backend svarer 404. */
export async function hentLagretPdf(url: string): Promise<Blob> {
  for (let forsok = 0; ; forsok++) {
    try {
      return await hentPdf(url);
    } catch (e) {
      if (!(e instanceof HttpError) || e.status !== 404 || forsok >= MAKS_FORSOK_VED_404) throw e;
      await new Promise((resolve) => setTimeout(resolve, VENT_FOR_NYTT_FORSOK_MS * 2 ** forsok));
    }
  }
}

export const utenRevalidering = {
  revalidateIfStale: false,
  revalidateOnFocus: false,
  revalidateOnReconnect: false,
};
