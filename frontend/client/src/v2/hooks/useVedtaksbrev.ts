import { vedtakUrl, VEDTAKSBREV_FILNAVN } from "../features/vedtak/vedtak";
import { usePdf } from "./usePdf";

/**
 * Henter vedtaksbrevet først når [apen] er sann. Hvert oppslag publiserer `VedtaksbrevVist`, så
 * SWR skal ikke hente brevet på nytt ved fokus eller ny tilkobling.
 */
export function useVedtaksbrev(id: string | undefined, apen: boolean) {
  return usePdf(id && apen ? `${vedtakUrl(id)}/brev-pdf` : null, VEDTAKSBREV_FILNAVN);
}
