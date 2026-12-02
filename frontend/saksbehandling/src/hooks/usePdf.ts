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
