import { fetchJson } from "../../utils/api";
import { HttpError, parseErrorPayload } from "../../utils/http";
import { EKSPERTBISTAND_API_PATH } from "../utils/constants";

export type RefusjonsforhandsvarselVedlegg = {
  id: string;
  filnavn: string;
};

export type RefusjonsforhandsvarselSvar = {
  id: string;
  tekst: string;
  innsendtTidspunkt: string;
  vedlegg: RefusjonsforhandsvarselVedlegg[];
};

export type Refusjonsforhandsvarsel = {
  id: string | null;
  status: "IKKE_SENDT" | "BESTILT" | "SENDT" | "FEILET";
  begrunnelseArbeidsgiver: string | null;
  sendtTidspunkt: string | null;
  svarfrist: string | null;
  journalfoert: boolean;
  varslet: boolean;
  kanSvare: boolean;
  stengtArsak: string | null;
  svar: RefusjonsforhandsvarselSvar | null;
};

const refusjonPath = (soknadId: string) => `${EKSPERTBISTAND_API_PATH}/${soknadId}/refusjon`;

export const refusjonsforhandsvarselPath = (soknadId: string, refusjonskravId: string) =>
  `${refusjonPath(soknadId)}/${encodeURIComponent(refusjonskravId)}/forhandsvarsel`;

export const refusjonsforhandsvarselBrevPath = (soknadId: string, refusjonskravId: string) =>
  `${refusjonsforhandsvarselPath(soknadId, refusjonskravId)}/brev`;

export const refusjonsforhandsvarselVedleggPath = (
  soknadId: string,
  refusjonskravId: string,
  vedleggId: string
) =>
  `${refusjonsforhandsvarselPath(soknadId, refusjonskravId)}/svar/vedlegg/${encodeURIComponent(vedleggId)}`;

export async function fetchRefusjonsforhandsvarsel(
  url: string
): Promise<Refusjonsforhandsvarsel | null> {
  return fetchJson<Refusjonsforhandsvarsel>(url);
}

export async function sendRefusjonsforhandsvarselSvar(
  soknadId: string,
  refusjonskravId: string,
  formData: FormData
): Promise<void> {
  const response = await fetch(`${refusjonsforhandsvarselPath(soknadId, refusjonskravId)}/svar`, {
    method: "POST",
    body: formData,
  });

  if (response.status === 201) return;

  const details = await parseErrorPayload(response);
  const message =
    response.status === 409
      ? "Svarmuligheten kan være stengt. Vi har ikke vist en kvittering. Kontroller status før du prøver igjen."
      : (details.message ?? "Kunne ikke sende inn de nye opplysningene akkurat nå.");

  throw new HttpError(message, {
    status: response.status,
    statusText: response.statusText,
    field: details.field ?? undefined,
    code: details.code ?? undefined,
  });
}
