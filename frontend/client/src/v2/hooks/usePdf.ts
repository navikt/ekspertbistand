import { useEffect, useState } from "react";
import useSWR from "swr";
import { fetchBlob } from "../../utils/api";
import type { HttpError } from "../../utils/http";
import type { PdfFil } from "../components/pdf";

export function usePdf(url: string | null, filnavn: string) {
  const { data, error, isLoading } = useSWR<Blob, HttpError>(url, fetchBlob, {
    revalidateIfStale: false,
    revalidateOnFocus: false,
    revalidateOnReconnect: false,
    shouldRetryOnError: false,
  });
  const [objectUrl, setObjectUrl] = useState<{ blob: Blob; url: string }>();

  useEffect(() => {
    if (!data) return;
    const url = URL.createObjectURL(data);
    // URL-en må opprettes og frigjøres i samme effekt, også i StrictMode.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setObjectUrl({ blob: data, url });
    return () => URL.revokeObjectURL(url);
  }, [data]);

  const fil: PdfFil | undefined =
    data && objectUrl?.blob === data ? { url: objectUrl.url, filnavn, innhold: data } : undefined;

  return { fil, error, isLoading: isLoading || (data !== undefined && !fil) };
}
