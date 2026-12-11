import { z } from "zod";
import { fetchJson } from "../../../utils/api";
import { HttpError } from "../../../utils/http";
import { EKSPERTBISTAND_API_PATH } from "../../utils/constants";

const avsluttetSoknadSchema = z.object({
  arsak: z.enum(["SOKNAD_TRUKKET", "SOKNAD_AVVIST"]),
  dato: z.string(),
  deltakerNavn: z.string(),
  virksomhetsnavn: z.string(),
  soknadssum: z.string().nullish(),
});

/** Speiler `AvsluttUtenVedtakArbeidsgiverDto` i backend. */
export type AvsluttetSoknad = z.infer<typeof avsluttetSoknadSchema>;
export type AvsluttetArsak = AvsluttetSoknad["arsak"];

export const avsluttUtenVedtakUrl = (id: string) =>
  `${EKSPERTBISTAND_API_PATH}/${id}/avslutt-uten-vedtak`;

export const avsluttetSoknadSti = (id: string) => `/v2/skjema/${id}/avsluttet`;

/** Søknadsstatusene som betyr at søknaden er trukket tilbake eller avvist uten vedtak. */
export const erAvsluttetUtenVedtak = (statusKey: string) =>
  statusKey === "trukket" || statusKey === "avvist";

export const brevFilnavn = (arsak: AvsluttetArsak) =>
  arsak === "SOKNAD_TRUKKET" ? "Søknad trukket tilbake.pdf" : "Søknad avvist.pdf";

/** Gir `null` når søknaden ikke er trukket tilbake eller avvist (404). */
export async function fetchAvsluttetSoknad(url: string): Promise<AvsluttetSoknad | null> {
  try {
    return avsluttetSoknadSchema.parse(await fetchJson<unknown>(url));
  } catch (error) {
    if (error instanceof HttpError && error.status === 404) return null;
    throw error;
  }
}
