import useSWR from "swr";
import type { HttpError } from "../../utils/http";
import {
  avsluttUtenVedtakUrl,
  brevFilnavn,
  fetchAvsluttetSoknad,
  type AvsluttetArsak,
  type AvsluttetSoknad,
} from "../features/avsluttUtenVedtak/avsluttUtenVedtak";
import { usePdf } from "./usePdf";

export function useAvsluttetSoknad(id: string | undefined) {
  const { data, error, isLoading } = useSWR<AvsluttetSoknad | null, HttpError>(
    id ? avsluttUtenVedtakUrl(id) : null,
    fetchAvsluttetSoknad
  );

  return { avsluttet: data, error, isLoading };
}

/** Henter brevet først når [apen] er sann, som vedtaksbrevet. */
export function useAvsluttetSoknadBrev(
  id: string | undefined,
  arsak: AvsluttetArsak | undefined,
  apen: boolean
) {
  return usePdf(
    id && arsak && apen ? `${avsluttUtenVedtakUrl(id)}/brev-pdf` : null,
    arsak ? brevFilnavn(arsak) : ""
  );
}
